"""임베딩."""

from fastapi import APIRouter, FastAPI, Request

from app.api.deps import Deps
from app.schemas.embeddings import EmbeddingRequest, EmbeddingResponse
from app.services.embedding_service import EmbeddingService

router = APIRouter()


def install(app: FastAPI, deps: Deps) -> None:
    app.state.embedding_service = EmbeddingService(deps.embedding_client)


@router.post("/embeddings")
async def embed(body: EmbeddingRequest, request: Request) -> EmbeddingResponse:
    service: EmbeddingService = request.app.state.embedding_service
    return await service.embed(body)
