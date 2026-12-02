"""제공자별 모델·키 여부·크레딧 소진 상태와 전체 기능에 쓰는 제공자. Spring이 관리자 알림과 AI 토큰 관리 화면에 쓴다."""

from datetime import datetime

from app.core.providers import LLMProvider, LLMTask
from app.schemas.base import CamelModel, RequestIdModel


class LlmStatusRequest(RequestIdModel):
    """activeProvider가 있으면 키가 있을 때 그 제공자로 바꾼다."""

    active_provider: LLMProvider | None = None


class ProviderStatusItem(CamelModel):
    """models는 이 제공자를 고르면 쓰는 모델이다. keyConfigured는 AI 서버에 API 키가 있는지다.

    quotaExhausted면 outageId와 outageSince가 있다. 같은 outageId는 같은 장애다.
    """

    provider: LLMProvider
    models: list[str]
    key_configured: bool
    quota_exhausted: bool
    outage_id: str | None
    outage_since: datetime | None


class TaskUsageItem(CamelModel):
    """지난 llm-status 응답 뒤로 모인 사용량. 한 번 돌려준 값은 다시 오지 않으니 Spring이 더해 저장한다.

    requests는 작업 요청 수, retried는 첫 시도가 실패해 다시 부른 요청 수, failed는 끝내 실패한 요청 수다.
    """

    provider: LLMProvider
    task: LLMTask
    requests: int
    retried: int
    failed: int
    input_tokens: int
    output_tokens: int


class LlmStatusResponse(RequestIdModel):
    active_provider: LLMProvider
    providers: list[ProviderStatusItem]
    usage: list[TaskUsageItem]
