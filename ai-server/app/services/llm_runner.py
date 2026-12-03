"""모든 LLM 호출의 단일 통로. 스키마 검사, 동시성 제한, 재시도, 메타 수집을 맡는다."""

import asyncio
import logging
import uuid
from collections.abc import Mapping, Sequence
from dataclasses import dataclass, replace
from datetime import UTC, datetime
from typing import Any

from app.clients.llm.base import LLMClient, LLMResponseError, LLMResult, schema_violation, timeout_error
from app.core.errors import AppError, ErrorCode
from app.core.providers import LLMProvider, LLMTask, ModelSpec
from app.domain.schema_builder import StrictSchema, assert_strict, conforms
from app.prompts.base import RenderedPrompt
from app.schemas.base import LlmMeta

logger = logging.getLogger(__name__)

# 지원자가 기다리는 호출이라 대기와 재시도까지 합쳐 timeout_s 안에 끝낸다.
_TURN_TASKS = {LLMTask.TURN_CHECK, LLMTask.CS_TURN_EVALUATION}


def total_meta(metas: Sequence[LlmMeta]) -> LlmMeta:
    """마지막 호출의 메타에 모든 호출의 사용량을 더한다."""
    return metas[-1].model_copy(
        update={
            "input_tokens": sum(meta.input_tokens for meta in metas),
            "output_tokens": sum(meta.output_tokens for meta in metas),
            "latency_ms": sum(meta.latency_ms for meta in metas),
        }
    )


@dataclass(frozen=True)
class RunResult:
    data: dict[str, Any]
    meta: LlmMeta


@dataclass(frozen=True)
class Outage:
    """제공자의 크레딧·한도 소진. 같은 제공자 호출이 다시 성공하면 끝난다. id로 같은 장애인지 가린다."""

    id: str
    since: datetime


@dataclass(frozen=True)
class ProviderStatus:
    provider: LLMProvider
    models: list[str]
    outage: Outage | None


@dataclass
class TaskUsage:
    """요청은 run 한 번이다. retried는 첫 시도가 실패해 다시 부른 요청, failed는 끝내 실패한 요청이다.
    토큰은 응답을 받은 모든 시도(스키마 위반으로 버린 응답 포함)의 합이다. 응답 전에 끊긴 시도의 토큰은 알 수 없다."""

    requests: int = 0
    retried: int = 0
    failed: int = 0
    input_tokens: int = 0
    output_tokens: int = 0


UsageKey = tuple[LLMProvider, LLMTask]


class LLMRunner:
    def __init__(
        self,
        clients: Mapping[LLMProvider, LLMClient],
        task_models: Mapping[LLMTask, ModelSpec],
        max_concurrency: int,
    ) -> None:
        self._clients = clients
        self._task_models = task_models
        self._semaphore = asyncio.Semaphore(max_concurrency)
        # 면접이 끝난 뒤의 평가가 몰려도 진행 중인 면접의 턴이 쓸 자리를 남긴다.
        self._background = asyncio.Semaphore(max(1, max_concurrency // 2))
        # shortcut: 장애 상태를 메모리에 두어 서버를 다시 켜면 같은 장애를 새 장애로 본다.
        # 여러 대로 늘리면 공용 저장소로 옮긴다.
        self._outages: dict[LLMProvider, Outage] = {}
        # shortcut: DB에 저장하지 못한 누적값은 AI 서버가 꺼지면 잃는다. 폴링·저장 재시도 동안에는 유지한다.
        self._usage: dict[UsageKey, TaskUsage] = {}
        self.usage_source = uuid.uuid4().hex

    def usage_snapshot(self) -> dict[UsageKey, TaskUsage]:
        """시작 이후 누적값을 반환한다. 수신 측은 저장한 누적값과의 차이만 더한다."""
        return {key: replace(value) for key, value in self._usage.items()}

    def _count(self, key: UsageKey) -> TaskUsage:
        # 응답을 받은 시점마다 같은 누적 카운터에 더한다.
        return self._usage.setdefault(key, TaskUsage())

    def use(self, task_models: Mapping[LLMTask, ModelSpec]) -> None:
        """작업별 모델을 바꾼다. 이미 시작한 호출은 원래 모델로 끝난다."""
        self._task_models = task_models

    def statuses(self) -> list[ProviderStatus]:
        """제공자마다 작업에 배치한 모델과 지금의 장애."""
        return [
            ProviderStatus(
                provider,
                sorted({spec.model for spec in self._task_models.values() if spec.provider is provider}),
                self._outages.get(provider),
            )
            for provider in LLMProvider
        ]

    async def run(self, task: LLMTask, prompt: RenderedPrompt, schema: StrictSchema, *, request_id: str) -> RunResult:
        assert_strict(schema)
        spec = self._task_models[task]
        key = (spec.provider, task)
        self._count(key).requests += 1
        try:
            result = await self._call(key, spec, prompt, schema)
        except AppError as exc:
            self._count(key).failed += 1
            logger.warning(
                "llm_failed requestId=%s task=%s model=%s promptVersion=%s code=%s",
                request_id,
                task,
                spec.model,
                prompt.prompt_version,
                exc.code,
            )
            if exc.code is ErrorCode.LLM_QUOTA_EXCEEDED:
                self._outages.setdefault(spec.provider, Outage(uuid.uuid4().hex, datetime.now(UTC)))
            raise
        self._outages.pop(spec.provider, None)
        meta = LlmMeta(
            provider=spec.provider,
            model=result.model,
            prompt_id=prompt.prompt_id,
            prompt_version=prompt.prompt_version,
            prompt_hash=prompt.prompt_hash,
            rubric_version=prompt.rubric_version,
            input_tokens=result.input_tokens,
            output_tokens=result.output_tokens,
            latency_ms=result.latency_ms,
        )
        logger.info("llm_done requestId=%s task=%s meta=%s", request_id, task, meta.model_dump_json(by_alias=True))
        return RunResult(result.data, meta)

    async def _call(self, key: UsageKey, spec: ModelSpec, prompt: RenderedPrompt, schema: StrictSchema) -> LLMResult:
        if key[1] not in _TURN_TASKS:
            async with self._background, self._semaphore:
                return await self._generate(key, spec, prompt, schema)
        try:
            async with asyncio.timeout(spec.timeout_s), self._semaphore:
                return await self._generate(key, spec, prompt, schema)
        except TimeoutError as exc:
            raise timeout_error() from exc

    async def _generate(
        self, key: UsageKey, spec: ModelSpec, prompt: RenderedPrompt, schema: StrictSchema
    ) -> LLMResult:
        """연결 오류·429·5xx·스키마 위반만 한 번 더 시도한다. 타임아웃은 재시도하지 않는다."""
        try:
            return await self._generate_once(key, spec, prompt, schema)
        except AppError as exc:
            if not exc.retryable:
                raise
        self._count(key).retried += 1
        return await self._generate_once(key, spec, prompt, schema)

    async def _generate_once(
        self, key: UsageKey, spec: ModelSpec, prompt: RenderedPrompt, schema: StrictSchema
    ) -> LLMResult:
        client = self._clients[spec.provider]
        try:
            result = await client.generate_json(spec=spec, system=prompt.system, user=prompt.user, schema=schema)
        except LLMResponseError as error:
            usage = self._count(key)
            usage.input_tokens += error.input_tokens
            usage.output_tokens += error.output_tokens
            raise
        usage = self._count(key)
        usage.input_tokens += result.input_tokens
        usage.output_tokens += result.output_tokens
        if not conforms(result.data, schema["schema"]):
            raise schema_violation("LLM 출력이 스키마와 다르다")
        return result
