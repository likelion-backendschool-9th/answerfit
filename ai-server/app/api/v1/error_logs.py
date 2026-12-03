"""관리자 오류 로그. Spring이 1분마다 읽어 가 DB에 저장한다."""

from fastapi import APIRouter, FastAPI

from app.api.deps import Deps
from app.core.logging import error_logs
from app.schemas.error_logs import ErrorLogItem, ErrorLogRequest, ErrorLogResponse

router = APIRouter()


def install(app: FastAPI, deps: Deps) -> None:
    return None


@router.post("/error-logs")
async def recent_error_logs(body: ErrorLogRequest) -> ErrorLogResponse:
    """after보다 뒤의 로그를 준다. bootId가 지금과 다르면(다시 띄웠으면) 남아 있는 로그를 모두 준다."""
    since = body.after if body.boot_id == error_logs.boot_id else 0
    return ErrorLogResponse(
        request_id=body.request_id,
        boot_id=error_logs.boot_id,
        entries=[ErrorLogItem(**vars(entry)) for entry in error_logs.after(since)],
    )
