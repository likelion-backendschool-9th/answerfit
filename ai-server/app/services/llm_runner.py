"""모든 LLM 호출의 단일 통로. 스키마 검사, 동시성 제한, 재시도, 메타 수집을 맡는다."""

import asyncio
import logging
from collections.abc import Mapping
from dataclasses import dataclass
from typing import Any

from app.clients.llm.base import LLMClient, LLMResult
from app.core.errors import AppError
from app.core.providers import LLMProvider, LLMTask, ModelSpec
from app.domain.schema_builder import StrictSchema, assert_strict
from app.prompts.base import RenderedPrompt
from app.schemas.base import LlmMeta

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class RunResult:
    data: dict[str, Any]
    meta: LlmMeta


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

    async def run(self, task: LLMTask, prompt: RenderedPrompt, schema: StrictSchema, *, request_id: str) -> RunResult:
        assert_strict(schema)
        spec = self._task_models[task]
        try:
            async with self._semaphore:
                result = await self._generate(spec, prompt, schema)
        except AppError as exc:
            logger.warning(
                "llm_failed requestId=%s task=%s model=%s promptVersion=%s code=%s",
                request_id,
                task,
                spec.model,
                prompt.prompt_version,
                exc.code,
            )
            raise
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

    async def _generate(self, spec: ModelSpec, prompt: RenderedPrompt, schema: StrictSchema) -> LLMResult:
        """연결 오류·429·5xx·스키마 위반만 한 번 더 시도한다. 타임아웃은 재시도하지 않는다."""
        client = self._clients[spec.provider]
        try:
            return await client.generate_json(spec=spec, system=prompt.system, user=prompt.user, schema=schema)
        except AppError as exc:
            if not exc.retryable:
                raise
        return await client.generate_json(spec=spec, system=prompt.system, user=prompt.user, schema=schema)
