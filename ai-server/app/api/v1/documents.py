"""서류 분석."""

from fastapi import APIRouter, FastAPI, Request

from app.api.deps import Deps
from app.schemas.documents import CompetencyExtractionRequest, CompetencyExtractionResponse
from app.services.documents.competency_extractor import CompetencyExtractor

router = APIRouter()


def install(app: FastAPI, deps: Deps) -> None:
    app.state.competency_extractor = CompetencyExtractor(
        deps.llm_runner, deps.rubrics, deps.settings.competency_timeout_s
    )


@router.post("/competency-extractions")
async def extract_competencies(body: CompetencyExtractionRequest, request: Request) -> CompetencyExtractionResponse:
    service: CompetencyExtractor = request.app.state.competency_extractor
    return await service.extract(body)
