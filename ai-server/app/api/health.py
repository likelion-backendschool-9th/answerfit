"""헬스 체크. 설정 검증에 실패하면 서버가 뜨지 않으므로 응답하면 설정은 읽힌 상태다."""

from fastapi import APIRouter

from app.schemas.base import HealthResponse

router = APIRouter()


@router.get("/internal/v1/health")
async def health() -> HealthResponse:
    return HealthResponse(status="UP", config_loaded=True)
