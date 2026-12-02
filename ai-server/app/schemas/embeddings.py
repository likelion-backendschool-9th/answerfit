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
    # 모델 입력 한도(8191토큰)를 넘으면 제공자 400이 502로 바뀌어 재시도되므로 글자 수로 먼저 막는다.
    texts: list[Annotated[str, Field(min_length=1, max_length=6000)]] = Field(min_length=1, max_length=100)
    purpose: EmbeddingPurpose


class EmbeddingResponse(RequestIdModel):
    """vectors는 요청한 texts와 순서가 같다."""

    model: str
    dimension: int
    vectors: list[list[float]]
