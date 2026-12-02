"""답변과 모범답안의 임베딩 유사도. 점수에는 넣지 않는다."""

import asyncio
import math
from collections.abc import Sequence

from app.clients.embedding_client import EmbeddingClient
from app.core.errors import AppError, ErrorCode
from app.schemas.cs import Similarity, StoredEmbedding

_DIGITS = 4


class SimilarityService:
    def __init__(self, client: EmbeddingClient, model: str, timeout_s: float) -> None:
        self._client = client
        self._model = model
        self._timeout_s = timeout_s

    async def compare(self, answer: str, model_answer: str, stored: StoredEmbedding | None) -> Similarity | None:
        """저장된 벡터의 모델이 지금 모델과 다르면 모범답안도 다시 임베딩한다. 비교할 수 없는 벡터면 None."""
        is_reusable = stored is not None and stored.model == self._model
        try:
            async with asyncio.timeout(self._timeout_s):
                result = await self._client.embed([answer] if is_reusable else [answer, model_answer])
        except TimeoutError as exc:
            raise AppError(ErrorCode.EMBEDDING_FAILED, "유사도 계산 시간이 초과되었다") from exc
        reference = stored.vector if stored is not None and is_reusable else result.vectors[1]
        value = cosine(result.vectors[0], reference)
        return None if value is None else Similarity(value=round(value, _DIGITS), model=result.model)


def cosine(left: Sequence[float], right: Sequence[float]) -> float | None:
    """길이가 다르거나 영벡터면 None."""
    norm = math.hypot(*left) * math.hypot(*right)
    if len(left) != len(right) or norm == 0:
        return None
    return math.sumprod(left, right) / norm
