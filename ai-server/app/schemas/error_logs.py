"""관리자 오류 로그 화면에 보낼 AI 서버의 최근 경고·오류."""

from datetime import datetime

from pydantic import Field

from app.schemas.base import CamelModel, RequestIdModel


class ErrorLogRequest(RequestIdModel):
    """bootId와 after는 Spring이 마지막으로 저장한 로그의 위치다. 처음이면 비운다."""

    boot_id: str = Field(default="", max_length=64)
    after: int = Field(default=0, ge=0)


class ErrorLogItem(CamelModel):
    """exception은 예외 종류와 호출 위치다. 예외 메시지는 원문이 섞일 수 있어 싣지 않는다."""

    seq: int
    at: datetime
    level: str
    logger: str
    message: str
    exception: str | None


class ErrorLogResponse(RequestIdModel):
    """bootId가 Spring이 보낸 값과 다르면 서버를 다시 띄운 것이라 seq가 1부터 다시 시작한다."""

    boot_id: str
    entries: list[ErrorLogItem]
