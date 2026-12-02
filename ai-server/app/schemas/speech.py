"""음성 요청·응답."""

from typing import Annotated

from pydantic import Field

from app.schemas.base import RequestIdModel


class TranscriptionRequest(RequestIdModel):
    audio_url: str = Field(min_length=1)
    content_type: str = Field(min_length=1)
    locale: str = Field(min_length=1)
    # Azure 구문 목록 한도 안에서 문제은행 용어만 보낸다.
    phrase_hints: list[Annotated[str, Field(min_length=1, max_length=50)]] = Field(default=[], max_length=100)


class TranscriptionResponse(RequestIdModel):
    """무음이면 text가 빈 문자열이다."""

    text: str
    duration_sec: float
    phrase_hints_applied: bool


class SpeechSynthesisRequest(RequestIdModel):
    # 질문 한 개를 읽는다. 길면 Azure가 거절해 502가 되므로 400으로 먼저 막는다.
    text: str = Field(min_length=1, max_length=1000)
    voice: str = Field(min_length=1)
    # 말하는 속도. 보통(0)에서 늘리거나 줄이는 백분율이다.
    rate: int = Field(default=0, ge=-30, le=30)
