"""Anthropic Messages 어댑터."""

import asyncio
import time

import anthropic
import httpx2
from anthropic import AsyncAnthropic

from app.clients.llm.base import (
    LLMResponseError,
    LLMResult,
    connection_error,
    invalid_response_error,
    parse_json_object,
    quota_exceeded,
    schema_violation,
    status_error,
    timeout_error,
    truncated_output,
)
from app.core.errors import AppError
from app.core.providers import ModelSpec
from app.domain.schema_builder import StrictSchema


class AnthropicClient:
    def __init__(self, api_key: str, http_client: httpx2.AsyncClient | None = None) -> None:
        # 재시도는 llm_runner가 맡으므로 SDK 재시도를 끈다.
        self._client = AsyncAnthropic(api_key=api_key, max_retries=0, http_client=http_client)

    async def generate_json(self, *, spec: ModelSpec, system: str, user: str, schema: StrictSchema) -> LLMResult:
        # 시작 시 validate_providers가 막는다.
        assert spec.effort != "none"
        started = time.monotonic()
        try:
            # SDK timeout은 구간별 제한이라 전체 시간은 asyncio.timeout으로 막는다.
            async with asyncio.timeout(spec.timeout_s):
                response = await self._client.messages.create(
                    model=spec.model,
                    max_tokens=spec.max_output_tokens,
                    # 공기업 원본 프롬프트는 사용자 메시지 하나로 보내 system이 비어 있다.
                    system=system or anthropic.omit,
                    messages=[{"role": "user", "content": user}],
                    output_config={
                        "effort": spec.effort,
                        "format": {"type": "json_schema", "schema": schema["schema"]},
                    },
                )
        except (TimeoutError, anthropic.APITimeoutError) as exc:
            raise timeout_error() from exc
        except anthropic.APIConnectionError as exc:
            raise connection_error() from exc
        except anthropic.APIStatusError as exc:
            if _out_of_credit(exc):
                raise quota_exceeded() from exc
            raise status_error(exc.status_code) from exc
        except anthropic.APIError as exc:
            raise invalid_response_error() from exc

        try:
            if response.stop_reason == "max_tokens":
                raise truncated_output()
            if response.stop_reason != "end_turn":
                raise schema_violation(f"LLM 출력이 완성되지 않았다({response.stop_reason})")
            # thinking 블록이 앞에 올 수 있어 첫 text 블록을 찾는다.
            text = next((block.text for block in response.content if block.type == "text"), None)
            return LLMResult(
                data=parse_json_object(text),
                model=response.model,
                input_tokens=response.usage.input_tokens,
                output_tokens=response.usage.output_tokens,
                latency_ms=int((time.monotonic() - started) * 1000),
            )
        except AppError as error:
            raise LLMResponseError(error, response.usage.input_tokens, response.usage.output_tokens) from error

    async def aclose(self) -> None:
        await self._client.close()


def _out_of_credit(exc: anthropic.APIStatusError) -> bool:
    """크레딧 부족은 402 billing_error나, 400과 "credit balance is too low" 문장으로 온다."""
    error = exc.body.get("error", exc.body) if isinstance(exc.body, dict) else None
    kind = error.get("type") if isinstance(error, dict) else None
    message = str(error.get("message", "")) if isinstance(error, dict) else ""
    details = error.get("details") if isinstance(error, dict) else None
    code = details.get("error_code") if isinstance(details, dict) else None
    return (
        exc.status_code == 402
        or kind == "billing_error"
        or "credit balance" in message.lower()
        or code == "enforced_spend_limit_reached"
    )
