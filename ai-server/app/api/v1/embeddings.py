"""임베딩."""

from fastapi import APIRouter, Request

from app.schemas.embeddings import EmbeddingRequest, EmbeddingResponse
from app.services.embedding_service import EmbeddingService

router = APIRouter()


@router.post("/embeddings")
async def embed(body: EmbeddingRequest, request: Request) -> EmbeddingResponse:
    service: EmbeddingService = request.app.state.embedding_service
    return await service.embed(body)
