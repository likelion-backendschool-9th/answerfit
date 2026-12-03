"""LLM 제공자 상태와 전체 기능에 쓸 제공자 선택."""

from fastapi import APIRouter, FastAPI, Request

from app.api.deps import Deps
from app.core.providers import has_key
from app.schemas.llm_status import LlmStatusRequest, LlmStatusResponse, ProviderStatusItem, TaskUsageItem
from app.services.llm_runner import LLMRunner

router = APIRouter()


def install(app: FastAPI, deps: Deps) -> None:
    return None


@router.post("/llm-status")
async def llm_status(body: LlmStatusRequest, request: Request) -> LlmStatusResponse:
    """activeProvider를 주면 키가 있을 때만 그 제공자로 바꾼다. Spring이 상태를 읽을 때마다 저장한 선택을 보내
    AI 서버를 다시 켜도 다음 확인에서 관리자의 선택으로 돌아온다.
    usage는 시작 이후 누적값이며 조회해도 비우지 않는다."""
    state = request.app.state
    runner: LLMRunner = state.llm_runner
    presets = state.provider_models
    wanted = body.active_provider
    if (
        wanted is not None
        and wanted in presets
        and has_key(state.settings, wanted)
        and body.provider_version > getattr(state, "provider_version", -1)
    ):
        runner.use(presets[wanted])
        state.llm_provider = wanted
        state.provider_version = body.provider_version
    providers = [
        ProviderStatusItem(
            provider=status.provider,
            models=sorted({spec.model for spec in presets.get(status.provider, {}).values()}),
            key_configured=status.provider in presets and has_key(state.settings, status.provider),
            quota_exhausted=status.outage is not None,
            outage_id=status.outage.id if status.outage else None,
            outage_since=status.outage.since if status.outage else None,
        )
        for status in runner.statuses()
    ]
    usage = [
        TaskUsageItem(
            provider=provider,
            task=task,
            requests=item.requests,
            retried=item.retried,
            failed=item.failed,
            input_tokens=item.input_tokens,
            output_tokens=item.output_tokens,
        )
        for (provider, task), item in runner.usage_snapshot().items()
    ]
    return LlmStatusResponse(
        request_id=body.request_id,
        usage_source=runner.usage_source,
        active_provider=state.llm_provider,
        providers=providers,
        usage=usage,
    )
