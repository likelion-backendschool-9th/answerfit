"""음성 요청·응답."""

from typing import Annotated, Literal

from pydantic import Field

from app.schemas.base import RequestIdModel

MAX_PHRASE_HINTS = 100
MAX_PHRASE_HINT_LENGTH = 50


class TranscriptionRequest(RequestIdModel):
    audio_url: str = Field(min_length=1)
    content_type: str = Field(min_length=1)
    locale: str = Field(min_length=1)
    # 문제은행 용어만 보낸다. Groq prompt 한도(224토큰)를 넘는 뒤쪽 용어는 STT 클라이언트가 뺀다.
    phrase_hints: list[Annotated[str, Field(min_length=1, max_length=MAX_PHRASE_HINT_LENGTH)]] = Field(
        default=[], max_length=MAX_PHRASE_HINTS
    )


class TranscriptionResponse(RequestIdModel):
    """무음이면 text가 빈 문자열이다."""

    text: str
    duration_sec: float
    phrase_hints_applied: bool


class SpeechSynthesisRequest(RequestIdModel):
    # 질문 한 개를 읽는다. 길면 Azure가 거절해 502가 되므로 400으로 먼저 막는다.
    text: str = Field(min_length=1, max_length=1000)
    voice: str = Field(min_length=1)
    rate: Literal["slow", "normal", "fast"] = "normal"
