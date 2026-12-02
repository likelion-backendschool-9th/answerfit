"""Spring만 호출할 수 있게 하는 내부 토큰 검증."""

import secrets

from fastapi import Request

from app.core.errors import AppError, ErrorCode
from app.core.settings import Settings


async def require_internal_token(request: Request) -> None:
    settings: Settings = request.app.state.settings
    sent = request.headers.get("X-Internal-Token", "")
    if not secrets.compare_digest(sent.encode(), settings.internal_token.get_secret_value().encode()):
        raise AppError(ErrorCode.UNAUTHORIZED_INTERNAL, "내부 토큰이 올바르지 않다")
