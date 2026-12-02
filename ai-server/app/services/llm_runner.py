"""모든 LLM 호출의 단일 통로. 스키마 검사, 동시성 제한, 재시도, 메타 수집을 맡는다."""

import asyncio
import logging
import uuid
from collections.abc import Mapping, Sequence
from dataclasses import dataclass
from datetime import UTC, datetime
from typing import Any

from app.clients.llm.base import LLMClient, LLMResult, schema_violation, timeout_error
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
        try:
            result = await self._call(task, spec, prompt, schema)
        except AppError as exc:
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

    async def _call(self, task: LLMTask, spec: ModelSpec, prompt: RenderedPrompt, schema: StrictSchema) -> LLMResult:
        if task not in _TURN_TASKS:
            async with self._background, self._semaphore:
                return await self._generate(spec, prompt, schema)
        try:
            async with asyncio.timeout(spec.timeout_s), self._semaphore:
                return await self._generate(spec, prompt, schema)
        except TimeoutError as exc:
            raise timeout_error() from exc

    async def _generate(self, spec: ModelSpec, prompt: RenderedPrompt, schema: StrictSchema) -> LLMResult:
        """연결 오류·429·5xx·스키마 위반만 한 번 더 시도한다. 타임아웃은 재시도하지 않는다."""
        try:
            return await self._generate_once(spec, prompt, schema)
        except AppError as exc:
            if not exc.retryable:
                raise
        return await self._generate_once(spec, prompt, schema)

    async def _generate_once(self, spec: ModelSpec, prompt: RenderedPrompt, schema: StrictSchema) -> LLMResult:
        client = self._clients[spec.provider]
        result = await client.generate_json(spec=spec, system=prompt.system, user=prompt.user, schema=schema)
        if not conforms(result.data, schema["schema"]):
            raise schema_violation("LLM 출력이 스키마와 다르다")
        return result
