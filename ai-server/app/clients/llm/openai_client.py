"""OpenAI Chat Completions 어댑터."""

import asyncio
import time

import httpx2
import openai
from openai import AsyncOpenAI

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


class OpenAIClient:
    def __init__(self, api_key: str, http_client: httpx2.AsyncClient | None = None) -> None:
        # 재시도는 llm_runner가 맡으므로 SDK 재시도를 끈다.
        self._client = AsyncOpenAI(api_key=api_key, max_retries=0, http_client=http_client)

    async def generate_json(self, *, spec: ModelSpec, system: str, user: str, schema: StrictSchema) -> LLMResult:
        started = time.monotonic()
        try:
            # SDK timeout은 구간별 제한이라 전체 시간은 asyncio.timeout으로 막는다.
            async with asyncio.timeout(spec.timeout_s):
                response = await self._client.chat.completions.create(
                    model=spec.model,
                    messages=[
                        *([{"role": "system", "content": system}] if system else []),
                        {"role": "user", "content": user},
                    ],
                    response_format={
                        "type": "json_schema",
                        "json_schema": {
                            "name": schema["name"],
                            "strict": schema["strict"],
                            "schema": schema["schema"],
                        },
                    },
                    max_completion_tokens=spec.max_output_tokens,
                    reasoning_effort=spec.effort,
                )
        except (TimeoutError, openai.APITimeoutError) as exc:
            raise timeout_error() from exc
        except openai.APIConnectionError as exc:
            raise connection_error() from exc
        except openai.APIStatusError as exc:
            # 크레딧·월 한도 소진은 429 insufficient_quota로 온다. 다른 429는 잠깐 뒤 풀리는 속도 제한이다.
            if exc.code == "insufficient_quota":
                raise quota_exceeded() from exc
            raise status_error(exc.status_code) from exc
        except openai.APIError as exc:
            raise invalid_response_error() from exc

        try:
            if not response.choices or response.usage is None:
                raise invalid_response_error()
            choice = response.choices[0]
            if choice.finish_reason == "length":
                raise truncated_output()
            if choice.message.refusal or choice.finish_reason != "stop":
                raise schema_violation(f"LLM 출력이 완성되지 않았다({choice.finish_reason})")
            return LLMResult(
                data=parse_json_object(choice.message.content),
                model=response.model,
                input_tokens=response.usage.prompt_tokens,
                output_tokens=response.usage.completion_tokens,
                latency_ms=int((time.monotonic() - started) * 1000),
            )
        except AppError as error:
            raise LLMResponseError(
                error,
                (response.usage.prompt_tokens if response.usage else 0),
                (response.usage.completion_tokens if response.usage else 0),
            ) from error

    async def aclose(self) -> None:
        await self._client.close()
