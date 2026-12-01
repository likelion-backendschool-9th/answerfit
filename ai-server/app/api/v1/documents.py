"""서류 분석."""

from fastapi import APIRouter, Request

from app.schemas.documents import CompetencyExtractionRequest, CompetencyExtractionResponse
from app.services.documents.competency_extractor import CompetencyExtractor

router = APIRouter()


@router.post("/competency-extractions")
async def extract_competencies(body: CompetencyExtractionRequest, request: Request) -> CompetencyExtractionResponse:
    service: CompetencyExtractor = request.app.state.competency_extractor
    return await service.extract(body)
