"""오류 코드, 공통 예외, 예외 핸들러."""

import json
import logging
from enum import StrEnum

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from app.schemas.base import ErrorResponse

logger = logging.getLogger(__name__)


class ErrorCode(StrEnum):
    http_status: int

    def __new__(cls, value: str, http_status: int):
        member = str.__new__(cls, value)
        member._value_ = value
        member.http_status = http_status
        return member

    INVALID_INPUT = ("INVALID_INPUT", 400)
    UNAUTHORIZED_INTERNAL = ("UNAUTHORIZED_INTERNAL", 401)
    TRACK_NOT_SUPPORTED = ("TRACK_NOT_SUPPORTED", 422)
    DOCUMENT_TEXT_UNAVAILABLE = ("DOCUMENT_TEXT_UNAVAILABLE", 422)
    QUESTION_GENERATION_FAILED = ("QUESTION_GENERATION_FAILED", 422)
    LLM_TIMEOUT = ("LLM_TIMEOUT", 504)
    LLM_UPSTREAM_ERROR = ("LLM_UPSTREAM_ERROR", 502)
    LLM_SCHEMA_VIOLATION = ("LLM_SCHEMA_VIOLATION", 502)
    # 크레딧·사용 한도 소진. 결제나 한도 상향 전까지 계속 실패한다.
    LLM_QUOTA_EXCEEDED = ("LLM_QUOTA_EXCEEDED", 503)
    AUDIO_FETCH_FAILED = ("AUDIO_FETCH_FAILED", 502)
    STT_FAILED = ("STT_FAILED", 502)
    # STT 제공자가 녹음을 거절했다(읽을 수 없는 녹음 등). 다시 보내도 같다. 키 문제는 SPEECH_NOT_CONFIGURED다.
    STT_REJECTED = ("STT_REJECTED", 422)
    TTS_FAILED = ("TTS_FAILED", 502)
    EMBEDDING_FAILED = ("EMBEDDING_FAILED", 502)
    SPEECH_NOT_CONFIGURED = ("SPEECH_NOT_CONFIGURED", 503)
    INTERNAL_ERROR = ("INTERNAL_ERROR", 500)
    # 시작 시에만 나므로 HTTP 응답으로 나가지 않는다.
    CONFIG_INVALID = ("CONFIG_INVALID", 500)


class AppError(Exception):
    """retryable은 같은 요청을 한 번 더 보낼 가치가 있는 외부 오류인지 나타낸다."""

    def __init__(self, code: ErrorCode, message: str, *, retryable: bool = False) -> None:
        super().__init__(f"{code}: {message}")
        self.code = code
        self.message = message
        self.retryable = retryable


async def _request_id(request: Request) -> str | None:
    """요청 본문의 requestId. 본문이 JSON이 아니면(녹음 파일) 주소의 requestId를 쓴다."""
    if value := request.query_params.get("requestId"):
        return value
    try:
        body = json.loads(await request.body())
    except ValueError:
        return None
    value = body.get("requestId") if isinstance(body, dict) else None
    return value if isinstance(value, str) else None


async def _error_response(request: Request, code: ErrorCode, message: str) -> JSONResponse:
    body = ErrorResponse(code=code, message=message, request_id=await _request_id(request))
    return JSONResponse(body.model_dump(by_alias=True), status_code=code.http_status)


async def _handle_app_error(request: Request, exc: Exception) -> JSONResponse:
    assert isinstance(exc, AppError)
    return await _error_response(request, exc.code, exc.message)


async def _handle_validation_error(request: Request, exc: Exception) -> JSONResponse:
    assert isinstance(exc, RequestValidationError)
    # 입력값(input, msg)에는 답변 원문이 들어갈 수 있어 위치와 오류 종류만 싣는다.
    details = [f"{'.'.join(map(str, error['loc']))}: {error['type']}" for error in exc.errors()]
    return await _error_response(request, ErrorCode.INVALID_INPUT, "; ".join(details))


async def _handle_unexpected_error(request: Request, exc: Exception) -> JSONResponse:
    """예상하지 못한 오류도 같은 형식으로 알린다. 이 시점에는 본문을 다시 읽을 수 없어 requestId가 없다."""
    # 관리자 오류 로그에서 찾을 수 있게 남긴다. 기록은 예외 종류와 호출 위치만 남긴다(app/core/logging.py).
    logger.error("unhandled_error path=%s type=%s", request.url.path, type(exc).__name__, exc_info=exc)
    body = ErrorResponse(code=ErrorCode.INTERNAL_ERROR, message="처리하지 못한 오류가 났다", request_id=None)
    return JSONResponse(body.model_dump(by_alias=True), status_code=ErrorCode.INTERNAL_ERROR.http_status)


def register_error_handlers(app: FastAPI) -> None:
    app.add_exception_handler(AppError, _handle_app_error)
    app.add_exception_handler(RequestValidationError, _handle_validation_error)
    app.add_exception_handler(Exception, _handle_unexpected_error)
