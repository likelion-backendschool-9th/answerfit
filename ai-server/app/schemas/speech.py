"""음성 요청·응답."""

from pydantic import Field

from app.schemas.base import RequestIdModel


class TranscriptionRequest(RequestIdModel):
    audio_url: str = Field(min_length=1)
    content_type: str = Field(min_length=1)
    locale: str = Field(min_length=1)
    phrase_hints: list[str] = []


class TranscriptionResponse(RequestIdModel):
    """무음이면 text가 빈 문자열이다."""

    text: str
    duration_sec: float
    phrase_hints_applied: bool


class SpeechSynthesisRequest(RequestIdModel):
    text: str = Field(min_length=1)
    voice: str = Field(min_length=1)
