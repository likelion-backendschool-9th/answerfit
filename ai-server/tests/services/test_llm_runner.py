import asyncio
import logging
from dataclasses import replace

import pytest

from app.clients.llm.base import (
    LLMResult,
    connection_error,
    quota_exceeded,
    schema_violation,
    status_error,
    timeout_error,
)
from app.core.errors import AppError, ErrorCode
from app.core.providers import LLMProvider, LLMTask, ModelSpec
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


async def test_quota_outage_starts_once_and_ends_on_success() -> None:
    client = FakeLLMClient([quota_exceeded(), quota_exceeded(), RESULT])
    runner = LLMRunner({LLMProvider.OPENAI: client}, TASK_MODELS, 2)

    def status(provider: LLMProvider):
        return next(item for item in runner.statuses() if item.provider is provider)

    assert (status(LLMProvider.OPENAI).models, status(LLMProvider.ANTHROPIC).models) == (["fake-model"], [])
    assert status(LLMProvider.OPENAI).outage is None

    outages = []
    for _ in range(2):
        with pytest.raises(AppError):
            await runner.run(LLMTask.TURN_CHECK, PROMPT, SCHEMA, request_id="req-1")
        outages.append(status(LLMProvider.OPENAI).outage)
    # 같은 장애가 이어지는 동안 ID가 바뀌지 않고, 소진은 재시도하지 않는다.
    assert outages[0] is not None and outages[0] is outages[1]
    assert client.calls == 2

    await runner.run(LLMTask.TURN_CHECK, PROMPT, SCHEMA, request_id="req-1")
    assert status(LLMProvider.OPENAI).outage is None


async def test_counts_requests_retries_failures_and_tokens_in_snapshots() -> None:
    bad = LLMResult({"wrong": "x"}, "actual-model", 5, 2, 10)
    # 1건: 스키마 위반 뒤 성공(재시도). 2건: 연결 오류 두 번으로 끝내 실패(재시도+실패).
    client = FakeLLMClient([bad, RESULT, connection_error(), connection_error()])
    runner = LLMRunner({LLMProvider.OPENAI: client}, TASK_MODELS, 2)
    await runner.run(LLMTask.THREAD_EVALUATION, PROMPT, SCHEMA, request_id="req-1")
    with pytest.raises(AppError):
        await runner.run(LLMTask.THREAD_EVALUATION, PROMPT, SCHEMA, request_id="req-2")

    usage = runner.usage_snapshot()[(LLMProvider.OPENAI, LLMTask.THREAD_EVALUATION)]
    assert (usage.requests, usage.retried, usage.failed) == (2, 2, 1)
    # 버린 응답의 토큰도 쓴 토큰이라 더한다.
    assert (usage.input_tokens, usage.output_tokens) == (5 + 11, 2 + 7)
    assert runner.usage_snapshot()[(LLMProvider.OPENAI, LLMTask.THREAD_EVALUATION)] == usage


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


@pytest.mark.parametrize("task", [LLMTask.TURN_CHECK, LLMTask.CS_TURN_EVALUATION])
async def test_turn_timeout_covers_retry(task: LLMTask, caplog: pytest.LogCaptureFixture) -> None:
    class HangingRetryClient(FakeLLMClient):
        async def generate_json(self, **_) -> LLMResult:
            self.calls += 1
            if self.calls == 1:
                raise connection_error()
            await asyncio.sleep(5)
            return RESULT

    models = {**TASK_MODELS, task: replace(TASK_MODELS[task], timeout_s=0.05)}
    client = HangingRetryClient([])
    runner = LLMRunner({LLMProvider.OPENAI: client}, models, 2)
    with pytest.raises(AppError) as caught:
        await runner.run(task, PROMPT, SCHEMA, request_id="req-1")
    assert caught.value.code is ErrorCode.LLM_TIMEOUT
    assert client.calls == 2
    assert "LLM_TIMEOUT" in caplog.text


async def test_turn_timeout_covers_queue_wait() -> None:
    class GatedClient(FakeLLMClient):
        async def generate_json(self, **_) -> LLMResult:
            self.calls += 1
            await gate.wait()
            return RESULT

    gate = asyncio.Event()
    models = {task: replace(spec, timeout_s=0.05) for task, spec in TASK_MODELS.items()}
    client = GatedClient([])
    runner = LLMRunner({LLMProvider.OPENAI: client}, models, 1)
    # 실시간이 아닌 작업의 시간 제한은 클라이언트가 호출마다 건다.
    evaluation = asyncio.create_task(runner.run(LLMTask.THREAD_EVALUATION, PROMPT, SCHEMA, request_id="eval"))
    await asyncio.sleep(0)
    with pytest.raises(AppError) as caught:
        await runner.run(LLMTask.TURN_CHECK, PROMPT, SCHEMA, request_id="turn")
    assert caught.value.code is ErrorCode.LLM_TIMEOUT
    assert client.calls == 1
    gate.set()
    assert (await evaluation).data == RESULT.data
    assert (await runner.run(LLMTask.TURN_CHECK, PROMPT, SCHEMA, request_id="turn")).data == RESULT.data


async def test_logs_only_meta(caplog: pytest.LogCaptureFixture) -> None:
    caplog.set_level(logging.DEBUG)
    await run(FakeLLMClient([RESULT]))
    with pytest.raises(AppError):
        await run(FakeLLMClient([timeout_error()]))
    assert "req-1" in caplog.text and "LLM_TIMEOUT" in caplog.text
    assert "원문" not in caplog.text


BAD = LLMResult({"evidence": 1}, "actual-model", 11, 7, 120)


async def test_output_not_matching_schema_is_retried_once() -> None:
    client = FakeLLMClient([BAD, RESULT])
    assert (await run(client)).data == RESULT.data
    assert client.calls == 2


async def test_output_never_matching_schema_is_a_violation() -> None:
    with pytest.raises(AppError) as caught:
        await run(FakeLLMClient([BAD, BAD]))
    assert caught.value.code is ErrorCode.LLM_SCHEMA_VIOLATION


async def test_background_calls_leave_room_for_turns() -> None:
    class GatedClient(FakeLLMClient):
        running = 0

        async def generate_json(self, *, spec: ModelSpec, **_) -> LLMResult:
            if spec is not TASK_MODELS[LLMTask.THREAD_EVALUATION]:
                return RESULT
            self.running += 1
            await gate.wait()
            return RESULT

    gate = asyncio.Event()
    client = GatedClient([])
    models = {**TASK_MODELS, LLMTask.TURN_CHECK: replace(TASK_MODELS[LLMTask.TURN_CHECK], timeout_s=1)}
    runner = LLMRunner({LLMProvider.OPENAI: client}, models, 4)
    evaluations = [
        asyncio.create_task(runner.run(LLMTask.THREAD_EVALUATION, PROMPT, SCHEMA, request_id="eval")) for _ in range(6)
    ]
    await asyncio.sleep(0.01)
    assert client.running == 2
    assert (await runner.run(LLMTask.TURN_CHECK, PROMPT, SCHEMA, request_id="turn")).data == RESULT.data
    gate.set()
    await asyncio.gather(*evaluations)


async def test_counts_tokens_when_adapter_rejects_the_response() -> None:
    from app.clients.llm.base import LLMResponseError, truncated_output

    runner = LLMRunner(
        {LLMProvider.OPENAI: FakeLLMClient([LLMResponseError(truncated_output(), 9, 4)])}, TASK_MODELS, 2
    )
    with pytest.raises(AppError):
        await runner.run(LLMTask.THREAD_EVALUATION, PROMPT, SCHEMA, request_id="req")
    usage = runner.usage_snapshot()[(LLMProvider.OPENAI, LLMTask.THREAD_EVALUATION)]
    assert (usage.requests, usage.failed, usage.input_tokens, usage.output_tokens) == (1, 1, 9, 4)
