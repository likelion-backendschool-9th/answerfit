"""한도를 넘는 서류를 조각내 직무역량과 가까운 부분만 남긴다(#139).

조각과 벡터는 저장하지 않고 요청마다 만든다. 이 서버는 DB에 연결하지 않는다.
"""

import asyncio
import logging
import math
import re
from collections.abc import Sequence
from typing import Protocol

from app.clients.embedding_client import EmbeddingResult
from app.core.errors import AppError

logger = logging.getLogger(__name__)

CHUNK_CHARS = 1000
# 한 번의 임베딩 요청에 넣는 조각 수. 요청 하나의 토큰 한도를 넘지 않게 나눈다.
_BATCH = 200
# 고른 조각 사이에 빠진 부분이 있다는 표시
GAP = "\n…\n"
_PARAGRAPH = re.compile(r"\n\s*\n")
_SENTENCE = re.compile(r"(?<=[.!?。])\s+|\n")


def split_chunks(text: str, size: int = CHUNK_CHARS) -> list[str]:
    """문단을 size자 안팎으로 묶는다. 긴 문단은 문장에서, 긴 문장은 size에서 자른다."""
    pieces: list[str] = []
    for paragraph in _PARAGRAPH.split(text):
        paragraph = paragraph.strip()
        if not paragraph:
            continue
        if len(paragraph) <= size:
            pieces.append(paragraph)
            continue
        for sentence in filter(None, (part.strip() for part in _SENTENCE.split(paragraph))):
            pieces += [sentence[start : start + size] for start in range(0, len(sentence), size)]
    chunks: list[str] = []
    for piece in pieces:
        if chunks and len(chunks[-1]) + 1 + len(piece) <= size:
            chunks[-1] += "\n" + piece
        else:
            chunks.append(piece)
    return chunks


def pick(chunks: Sequence[str], scores: Sequence[float] | None, limit: int) -> list[int]:
    """limit자 안에서 점수가 높은 조각부터 고르고 원래 순서로 돌려준다. 점수가 없으면 서류 전체에서 고르게 고른다."""
    if scores is None:
        # 들어갈 만큼을 같은 간격으로 먼저 고르고, 남는 자리는 앞에서부터 채운다.
        count = len(chunks)
        fits = max(1, min(count, int(limit / (sum(map(len, chunks)) / count + len(GAP)))))
        spread = [i * count // fits for i in range(fits)]
        order = spread + [index for index in range(count) if index not in spread]
    else:
        order = sorted(range(len(chunks)), key=lambda index: -scores[index])
    picked: list[int] = []
    used = 0
    for index in order:
        cost = len(chunks[index]) + (len(GAP) if picked else 0)
        if used + cost <= limit:
            picked.append(index)
            used += cost
    return sorted(picked)


class Embedder(Protocol):
    async def embed(self, texts: Sequence[str]) -> EmbeddingResult: ...


class DocumentExcerpter:
    """timeout_s는 발췌 단계 전체의 상한이다. 넘으면 검색 없이 고르게 골라 질문 생성 시간을 남긴다."""

    def __init__(self, embedder: Embedder, limit: int, timeout_s: float) -> None:
        self._embedder = embedder
        self._limit = limit
        self._timeout_s = timeout_s

    async def excerpt(self, texts: Sequence[str], queries: Sequence[str], request_id: str) -> list[str]:
        """서류마다 한도 안이면 그대로, 넘으면 고른 조각을 GAP으로 이어 돌려준다.

        긴 서류가 여럿이어도 검색어와 모든 조각을 한 번에 임베딩한다. 서류마다 차례로 부르면
        임베딩이 느릴 때 시간 초과를 서류 수만큼 기다리게 된다.
        """
        long = [index for index, text in enumerate(texts) if len(text) > self._limit]
        if not long:
            return list(texts)
        chunks = {index: split_chunks(texts[index]) for index in long}
        scores = await self._scores(chunks, queries, request_id) if queries else None
        excerpts = list(texts)
        for index, pieces in chunks.items():
            picked = pick(pieces, None if scores is None else scores[index], self._limit)
            excerpts[index] = GAP.join(pieces[position] for position in picked)
        return excerpts

    async def _scores(
        self, chunks: dict[int, list[str]], queries: Sequence[str], request_id: str
    ) -> dict[int, list[float]] | None:
        texts = [*queries, *(chunk for pieces in chunks.values() for chunk in pieces)]
        batches = [texts[start : start + _BATCH] for start in range(0, len(texts), _BATCH)]
        try:
            async with asyncio.timeout(self._timeout_s):
                results = await asyncio.gather(*(self._embedder.embed(batch) for batch in batches))
        except (AppError, TimeoutError):
            # 검색을 못 해도 질문은 만든다. 서류 전체에서 고르게 고른다.
            logger.warning("exp_excerpt_embedding_failed requestId=%s chunks=%d", request_id, len(texts) - len(queries))
            return None
        vectors = [vector for result in results for vector in result.vectors]
        query_vectors = vectors[: len(queries)]
        scores: dict[int, list[float]] = {}
        position = len(queries)
        for index, pieces in chunks.items():
            scores[index] = [
                max(_cosine(chunk, query) for query in query_vectors)
                for chunk in vectors[position : position + len(pieces)]
            ]
            position += len(pieces)
        return scores


def _cosine(left: Sequence[float], right: Sequence[float]) -> float:
    norm = math.hypot(*left) * math.hypot(*right)
    return sum(a * b for a, b in zip(left, right, strict=True)) / norm if norm else 0.0
