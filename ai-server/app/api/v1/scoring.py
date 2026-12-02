"""섹션 점수."""

from fastapi import APIRouter, FastAPI, Request

from app.api.deps import Deps
from app.schemas.scoring import SectionScoreRequest, SectionScoreResponse
from app.services.scoring_service import ScoringService

router = APIRouter()


def install(app: FastAPI, deps: Deps) -> None:
    app.state.scoring_service = ScoringService(deps.rubrics)


@router.post("/section-scores")
async def score_section(body: SectionScoreRequest, request: Request) -> SectionScoreResponse:
    service: ScoringService = request.app.state.scoring_service
    return await service.score_section(body)
