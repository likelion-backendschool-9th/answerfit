"""텍스트 임베딩을 만든다. 벡터 저장과 검색은 Spring이 한다."""

import logging

from app.clients.embedding_client import EmbeddingClient
from app.schemas.embeddings import EmbeddingRequest, EmbeddingResponse

logger = logging.getLogger(__name__)


class EmbeddingService:
    def __init__(self, client: EmbeddingClient) -> None:
        self._client = client

    async def embed(self, request: EmbeddingRequest) -> EmbeddingResponse:
        result = await self._client.embed(request.texts)
        logger.info(
            "embedding_done requestId=%s purpose=%s model=%s count=%d",
            request.request_id,
            request.purpose,
            result.model,
            len(result.vectors),
        )
        return EmbeddingResponse(
            request_id=request.request_id,
            model=result.model,
            dimension=len(result.vectors[0]),
            vectors=result.vectors,
        )
