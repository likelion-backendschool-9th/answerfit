import asyncio
import logging

import pytest

from app.clients.llm.base import LLMResult, connection_error, schema_violation, status_error, timeout_error
from app.core.errors import AppError, ErrorCode
from app.core.providers import LLMProvider, LLMTask
from app.prompts.base import RenderedPrompt
from app.services.llm_runner import LLMRunner
from tests.fakes import SCHEMA, TASK_MODELS, FakeLLMClient

PROMPT = RenderedPrompt("sample", "v1", "시스템 원문", "지원자 답변 원문", "private-v4")
RESULT = LLMResult({"evidence": "LLM 응답 원문"}, "actual-model", 11, 7, 120)


async def run(client: FakeLLMClient, task: LLMTask = LLMTask.TURN_CHECK):
    runner = LLMRunner({LLMProvider.OPENAI: client}, TASK_MODELS, 2)
    return await runner.run(task, PROMPT, SCHEMA, request_id="req-1")


async def test_collects_meta() -> None:
    result = await run(FakeLLMClient([RESULT]))
    assert result.data == RESULT.data
    assert result.meta.model_dump(by_alias=True) == {
        "provider": "openai",
        "model": "actual-model",
        "promptId": "sample",
        "promptVersion": "v1",
        "promptHash": PROMPT.prompt_hash,
        "rubricVersion": "private-v4",
        "inputTokens": 11,
        "outputTokens": 7,
        "latencyMs": 120,
    }
    assert len(PROMPT.prompt_hash) == 16


@pytest.mark.parametrize("error", [schema_violation("잘림"), connection_error(), status_error(429), status_error(503)])
async def test_retries_once_then_succeeds(error: AppError) -> None:
    client = FakeLLMClient([error, RESULT])
    assert (await run(client)).data == RESULT.data
    assert client.calls == 2


async def test_gives_up_after_one_retry() -> None:
    client = FakeLLMClient([schema_violation("잘림"), schema_violation("잘림")])
    with pytest.raises(AppError) as caught:
        await run(client)
    assert caught.value.code is ErrorCode.LLM_SCHEMA_VIOLATION
    assert client.calls == 2


@pytest.mark.parametrize("task", [LLMTask.TURN_CHECK, LLMTask.CS_TURN_EVALUATION, LLMTask.THREAD_EVALUATION])
@pytest.mark.parametrize("error", [timeout_error(), status_error(400)])
async def test_does_not_retry(task: LLMTask, error: AppError) -> None:
    client = FakeLLMClient([error])
    with pytest.raises(AppError):
        await run(client, task)
    assert client.calls == 1


async def test_rejects_bad_schema_before_calling() -> None:
    client = FakeLLMClient([RESULT])
    runner = LLMRunner({LLMProvider.OPENAI: client}, TASK_MODELS, 2)
    with pytest.raises(ValueError):
        await runner.run(LLMTask.TURN_CHECK, PROMPT, {**SCHEMA, "strict": False}, request_id="req-1")
    assert client.calls == 0


async def test_limits_concurrency() -> None:
    running = peak = 0

    class SlowClient(FakeLLMClient):
        async def generate_json(self, **_) -> LLMResult:
            nonlocal running, peak
            running += 1
            peak = max(peak, running)
            await asyncio.sleep(0.01)
            running -= 1
            return RESULT

    runner = LLMRunner({LLMProvider.OPENAI: SlowClient([])}, TASK_MODELS, 2)
    await asyncio.gather(*(runner.run(LLMTask.TURN_CHECK, PROMPT, SCHEMA, request_id="r") for _ in range(6)))
    assert peak == 2


async def test_logs_only_meta(caplog: pytest.LogCaptureFixture) -> None:
    caplog.set_level(logging.DEBUG)
    await run(FakeLLMClient([RESULT]))
    with pytest.raises(AppError):
        await run(FakeLLMClient([timeout_error()]))
    assert "req-1" in caplog.text and "LLM_TIMEOUT" in caplog.text
    assert "원문" not in caplog.text
