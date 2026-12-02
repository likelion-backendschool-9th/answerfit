"""OpenAI 임베딩 어댑터."""

import asyncio
from collections.abc import Sequence
from dataclasses import dataclass

import httpx2
import openai
from openai import AsyncOpenAI

from app.core.errors import AppError, ErrorCode


@dataclass(frozen=True)
class EmbeddingResult:
    model: str
    vectors: list[list[float]]


class EmbeddingClient:
    def __init__(
        self, api_key: str, model: str, timeout_s: float, http_client: httpx2.AsyncClient | None = None
    ) -> None:
        self._client = AsyncOpenAI(api_key=api_key, max_retries=0, http_client=http_client)
        self._model = model
        self._timeout_s = timeout_s

    async def embed(self, texts: Sequence[str]) -> EmbeddingResult:
        try:
            async with asyncio.timeout(self._timeout_s):
                response = await self._client.embeddings.create(
                    model=self._model, input=list(texts), encoding_format="float"
                )
        except (TimeoutError, openai.APIError) as exc:
            raise AppError(ErrorCode.EMBEDDING_FAILED, "임베딩을 만들지 못했다") from exc
        # 응답 순서가 요청 순서와 다를 수 있어 index로 맞춘다.
        items = sorted(response.data, key=lambda item: item.index)
        if [item.index for item in items] != list(range(len(texts))):
            raise AppError(ErrorCode.EMBEDDING_FAILED, "임베딩 개수가 요청과 다르다")
        return EmbeddingResult(response.model, [item.embedding for item in items])

    async def aclose(self) -> None:
        await self._client.close()
