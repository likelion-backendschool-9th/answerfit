"""LLM 제공자 상태."""

from fastapi import APIRouter, FastAPI, Request

from app.api.deps import Deps
from app.schemas.llm_status import LlmStatusRequest, LlmStatusResponse, ProviderStatusItem
from app.services.llm_runner import LLMRunner

router = APIRouter()


def install(app: FastAPI, deps: Deps) -> None:
    return None


@router.post("/llm-status")
async def llm_status(body: LlmStatusRequest, request: Request) -> LlmStatusResponse:
    runner: LLMRunner = request.app.state.llm_runner
    providers = [
        ProviderStatusItem(
            provider=status.provider,
            models=status.models,
            quota_exhausted=status.outage is not None,
            outage_id=status.outage.id if status.outage else None,
            outage_since=status.outage.since if status.outage else None,
        )
        for status in runner.statuses()
    ]
    return LlmStatusResponse(request_id=body.request_id, providers=providers)
