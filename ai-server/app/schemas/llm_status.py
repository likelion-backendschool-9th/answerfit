"""제공자별 사용 모델과 크레딧·한도 소진 상태. Spring이 관리자 알림과 AI 토큰 관리 화면에 쓴다."""

from datetime import datetime

from app.core.providers import LLMProvider
from app.schemas.base import CamelModel, RequestIdModel


class LlmStatusRequest(RequestIdModel):
    pass


class ProviderStatusItem(CamelModel):
    """quotaExhausted면 outageId와 outageSince가 있다. 같은 outageId는 같은 장애다."""

    provider: LLMProvider
    models: list[str]
    quota_exhausted: bool
    outage_id: str | None
    outage_since: datetime | None


class LlmStatusResponse(RequestIdModel):
    providers: list[ProviderStatusItem]
