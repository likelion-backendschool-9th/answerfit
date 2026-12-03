"""LLM 클라이언트 계약과 두 제공자가 함께 쓰는 오류 변환."""

import json
from dataclasses import dataclass
from typing import Any, Protocol

from app.core.errors import AppError, ErrorCode
from app.core.providers import ModelSpec
from app.domain.schema_builder import StrictSchema


@dataclass(frozen=True)
class LLMResult:
    data: dict[str, Any]
    model: str
    input_tokens: int
    output_tokens: int
    latency_ms: int


class LLMResponseError(AppError):
    """응답은 왔지만 출력 검증에 실패한 시도도 사용한 토큰을 보존한다."""

    def __init__(self, error: AppError, input_tokens: int, output_tokens: int) -> None:
        super().__init__(error.code, error.message, retryable=error.retryable)
        self.input_tokens = input_tokens
        self.output_tokens = output_tokens


class LLMClient(Protocol):
    async def generate_json(self, *, spec: ModelSpec, system: str, user: str, schema: StrictSchema) -> LLMResult: ...

    async def aclose(self) -> None: ...


def timeout_error() -> AppError:
    return AppError(ErrorCode.LLM_TIMEOUT, "LLM 응답 시간이 초과되었다")


def connection_error() -> AppError:
    return AppError(ErrorCode.LLM_UPSTREAM_ERROR, "LLM 제공자에 연결하지 못했다", retryable=True)


def status_error(status: int) -> AppError:
    retryable = status == 429 or status >= 500
    return AppError(ErrorCode.LLM_UPSTREAM_ERROR, f"LLM 제공자 오류(HTTP {status})", retryable=retryable)


def quota_exceeded() -> AppError:
    """크레딧·사용 한도 소진. 다시 불러도 실패하므로 재시도하지 않는다."""
    return AppError(ErrorCode.LLM_QUOTA_EXCEEDED, "LLM 제공자의 크레딧이나 사용 한도가 소진됐다")


def invalid_response_error() -> AppError:
    return AppError(ErrorCode.LLM_UPSTREAM_ERROR, "LLM 제공자의 응답을 읽지 못했다")


def schema_violation(reason: str) -> AppError:
    return AppError(ErrorCode.LLM_SCHEMA_VIOLATION, reason, retryable=True)


def truncated_output() -> AppError:
    """출력 토큰 한도에서 잘렸다. 같은 한도로 다시 부르면 또 잘리므로 재시도하지 않는다."""
    return AppError(ErrorCode.LLM_SCHEMA_VIOLATION, "LLM 출력이 토큰 한도에서 잘렸다")


def parse_json_object(text: str | None) -> dict[str, Any]:
    try:
        data = json.loads(text or "")
    except ValueError as exc:
        raise schema_violation("LLM 출력이 JSON이 아니다") from exc
    if not isinstance(data, dict):
        raise schema_violation("LLM 출력이 JSON 객체가 아니다")
    return data
