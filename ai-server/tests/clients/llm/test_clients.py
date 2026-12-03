"""실제 SDK에 가짜 HTTP 응답을 물려 파싱과 오류 변환을 확인한다."""

import asyncio
import json
from collections.abc import Callable
from typing import Any

import httpx2
import pytest

from app.clients.llm.anthropic_client import AnthropicClient
from app.clients.llm.openai_client import OpenAIClient
from app.core.errors import AppError, ErrorCode
from app.core.providers import LLMProvider, ModelSpec
from tests.fakes import SCHEMA

Handler = Callable[[httpx2.Request], Any]
CLIENTS = {LLMProvider.OPENAI: OpenAIClient, LLMProvider.ANTHROPIC: AnthropicClient}
ANSWER = json.dumps({"evidence": "근거"}, ensure_ascii=False)
both_providers = pytest.mark.parametrize("provider", list(LLMProvider))


def body(provider: LLMProvider, text: str = ANSWER, stop: str | None = None) -> dict[str, Any]:
    if provider is LLMProvider.OPENAI:
        message = {"role": "assistant", "content": text, "refusal": None}
        return {
            "id": "c1",
            "object": "chat.completion",
            "created": 1,
            "model": "actual-model",
            "choices": [{"index": 0, "finish_reason": stop or "stop", "message": message}],
            "usage": {"prompt_tokens": 11, "completion_tokens": 7, "total_tokens": 18},
        }
    return {
        "id": "m1",
        "type": "message",
        "role": "assistant",
        "model": "actual-model",
        "content": [{"type": "thinking", "thinking": "", "signature": "s"}, {"type": "text", "text": text}],
        "stop_reason": stop or "end_turn",
        "stop_sequence": None,
        "usage": {"input_tokens": 11, "output_tokens": 7},
    }


async def call(provider: LLMProvider, handler: Handler, timeout_s: float = 5, system: str = "시스템"):
    client = CLIENTS[provider]("key", httpx2.AsyncClient(transport=httpx2.MockTransport(handler)))
    spec = ModelSpec(provider, "requested-model", "low", 800, timeout_s)
    try:
        return await client.generate_json(spec=spec, system=system, user="사용자", schema=SCHEMA)
    finally:
        await client.aclose()


async def call_error(provider: LLMProvider, handler: Handler, timeout_s: float = 5) -> AppError:
    with pytest.raises(AppError) as caught:
        await call(provider, handler, timeout_s=timeout_s)
    return caught.value


@both_providers
async def test_parses_structured_output(provider: LLMProvider) -> None:
    result = await call(provider, lambda _: httpx2.Response(200, json=body(provider)))
    assert result.data == {"evidence": "근거"}
    assert (result.model, result.input_tokens, result.output_tokens) == ("actual-model", 11, 7)


@both_providers
async def test_sends_schema_and_effort(provider: LLMProvider) -> None:
    sent: list[dict[str, Any]] = []

    def handler(request: httpx2.Request) -> httpx2.Response:
        sent.append(json.loads(request.content))
        return httpx2.Response(200, json=body(provider))

    await call(provider, handler)
    assert "temperature" not in sent[0]
    if provider is LLMProvider.ANTHROPIC:
        assert sent[0]["output_config"] == {
            "effort": "low",
            "format": {"type": "json_schema", "schema": SCHEMA["schema"]},
        }
        assert sent[0]["system"] == "시스템"
        return
    assert sent[0]["response_format"] == {"type": "json_schema", "json_schema": SCHEMA}
    assert sent[0]["messages"][0] == {"role": "system", "content": "시스템"}
    assert sent[0]["reasoning_effort"] == "low"


@both_providers
async def test_empty_system_is_not_sent(provider: LLMProvider) -> None:
    """공기업 원본 프롬프트는 사용자 메시지 하나로 보낸다."""
    sent: list[dict[str, Any]] = []

    def handler(request: httpx2.Request) -> httpx2.Response:
        sent.append(json.loads(request.content))
        return httpx2.Response(200, json=body(provider))

    await call(provider, handler, system="")
    assert "system" not in sent[0]
    assert sent[0]["messages"] == [{"role": "user", "content": "사용자"}]


@pytest.mark.parametrize(
    ("provider", "stop", "text", "retryable"),
    [
        # 토큰 한도에서 잘린 출력은 같은 한도로 다시 불러도 잘리므로 재시도하지 않는다.
        (LLMProvider.OPENAI, "length", ANSWER, False),
        (LLMProvider.OPENAI, "content_filter", ANSWER, True),
        (LLMProvider.OPENAI, None, "{", True),
        (LLMProvider.OPENAI, None, "[]", True),
        (LLMProvider.ANTHROPIC, "max_tokens", ANSWER, False),
        (LLMProvider.ANTHROPIC, "refusal", ANSWER, True),
        (LLMProvider.ANTHROPIC, None, "{", True),
        (LLMProvider.ANTHROPIC, None, "[]", True),
    ],
)
async def test_incomplete_output_is_schema_violation(
    provider: LLMProvider, stop: str | None, text: str, retryable: bool
) -> None:
    error = await call_error(provider, lambda _: httpx2.Response(200, json=body(provider, text, stop)))
    assert (error.code, error.retryable) == (ErrorCode.LLM_SCHEMA_VIOLATION, retryable)


async def test_openai_refusal_is_schema_violation() -> None:
    response = body(LLMProvider.OPENAI)
    response["choices"][0]["message"]["refusal"] = "거절"
    error = await call_error(LLMProvider.OPENAI, lambda _: httpx2.Response(200, json=response))
    assert error.code is ErrorCode.LLM_SCHEMA_VIOLATION


@both_providers
@pytest.mark.parametrize(("status", "retryable"), [(400, False), (401, False), (429, True), (500, True), (529, True)])
async def test_http_error_is_not_retried_by_sdk(provider: LLMProvider, status: int, retryable: bool) -> None:
    calls = 0

    def handler(_: httpx2.Request) -> httpx2.Response:
        nonlocal calls
        calls += 1
        return httpx2.Response(status, json={"error": {"type": "x", "message": "답변 원문"}})

    error = await call_error(provider, handler)
    assert (error.code, error.retryable) == (ErrorCode.LLM_UPSTREAM_ERROR, retryable)
    assert "답변 원문" not in error.message
    assert calls == 1


@pytest.mark.parametrize(
    ("provider", "status", "error"),
    [
        (LLMProvider.ANTHROPIC, 402, {"type": "billing_error", "message": "결제 필요"}),
        (LLMProvider.ANTHROPIC, 400, {"type": "invalid_request_error", "message": "Your credit balance is too low"}),
        (LLMProvider.OPENAI, 429, {"type": "insufficient_quota", "code": "insufficient_quota", "message": "quota"}),
    ],
)
async def test_out_of_credit_is_quota_exceeded(provider: LLMProvider, status: int, error: dict[str, str]) -> None:
    body = {"type": "error", "error": error} if provider is LLMProvider.ANTHROPIC else {"error": error}
    caught = await call_error(provider, lambda _: httpx2.Response(status, json=body))
    assert (caught.code, caught.retryable) == (ErrorCode.LLM_QUOTA_EXCEEDED, False)


async def test_openai_rate_limit_is_not_quota() -> None:
    body = {"error": {"type": "requests", "code": "rate_limit_exceeded", "message": "slow down"}}
    caught = await call_error(LLMProvider.OPENAI, lambda _: httpx2.Response(429, json=body))
    assert (caught.code, caught.retryable) == (ErrorCode.LLM_UPSTREAM_ERROR, True)


@both_providers
async def test_connection_error_is_retryable(provider: LLMProvider) -> None:
    def handler(_: httpx2.Request) -> httpx2.Response:
        raise httpx2.ConnectError("refused")

    error = await call_error(provider, handler)
    assert (error.code, error.retryable) == (ErrorCode.LLM_UPSTREAM_ERROR, True)


@both_providers
async def test_total_timeout(provider: LLMProvider) -> None:
    async def handler(_: httpx2.Request) -> httpx2.Response:
        await asyncio.sleep(5)
        return httpx2.Response(200, json=body(provider))

    error = await call_error(provider, handler, timeout_s=0.05)
    assert (error.code, error.retryable) == (ErrorCode.LLM_TIMEOUT, False)


async def test_claude_enforced_spend_limit_is_not_retried() -> None:
    caught = await call_error(
        LLMProvider.ANTHROPIC,
        lambda _: httpx2.Response(
            429,
            json={
                "error": {
                    "type": "rate_limit_error",
                    "message": "usage limit",
                    "details": {"error_code": "enforced_spend_limit_reached"},
                }
            },
        ),
    )
    assert (caught.code, caught.retryable) == (ErrorCode.LLM_QUOTA_EXCEEDED, False)


@both_providers
@pytest.mark.parametrize("mode", ["truncated", "invalid_json", "refusal"])
async def test_discarded_response_keeps_token_usage(provider: LLMProvider, mode: str) -> None:
    from app.clients.llm.base import LLMResponseError

    stop = ("length" if provider is LLMProvider.OPENAI else "max_tokens") if mode == "truncated" else None
    data = body(provider, "not-json" if mode == "invalid_json" else ANSWER, stop)
    if mode == "refusal":
        if provider is LLMProvider.OPENAI:
            data["choices"][0]["message"]["refusal"] = "cannot answer"
        else:
            data["stop_reason"] = "refusal"
    caught = await call_error(provider, lambda _: httpx2.Response(200, json=data))
    assert isinstance(caught, LLMResponseError)
    assert (caught.input_tokens, caught.output_tokens) == (11, 7)
