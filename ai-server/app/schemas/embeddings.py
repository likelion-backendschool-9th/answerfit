"""임베딩 요청·응답."""

from enum import StrEnum
from typing import Annotated

from pydantic import Field

from app.schemas.base import RequestIdModel


class EmbeddingPurpose(StrEnum):
    MODEL_ANSWER = "MODEL_ANSWER"
    QUESTION = "QUESTION"
    ANSWER = "ANSWER"


class EmbeddingRequest(RequestIdModel):
    texts: list[Annotated[str, Field(min_length=1)]] = Field(min_length=1, max_length=100)
    purpose: EmbeddingPurpose


class EmbeddingResponse(RequestIdModel):
    """vectors는 요청한 texts와 순서가 같다."""

    model: str
    dimension: int
    vectors: list[list[float]]
