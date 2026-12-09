"""녹음 파일을 내려받아 텍스트로 바꾼다. 원문을 그대로 돌려주고 용어 정규화는 판정할 때 한다."""

import asyncio
import logging
from collections.abc import Collection, Sequence
from uuid import UUID

from app.clients.audio_fetcher import AudioFetcher
from app.clients.groq_stt import GroqSttClient
from app.core.errors import AppError, ErrorCode
from app.schemas.speech import TranscriptionRequest, TranscriptionResponse

logger = logging.getLogger(__name__)


class SttService:
    def __init__(
        self, fetcher: AudioFetcher, stt: GroqSttClient, content_types: Collection[str], timeout_s: float
    ) -> None:
        self._fetcher = fetcher
        self._stt = stt
        self._content_types = content_types
        self._timeout_s = timeout_s

    async def transcribe(self, request: TranscriptionRequest) -> TranscriptionResponse:
        self._stt.require_configured()
        content_type = self._content_type(request.content_type)
        try:
            async with asyncio.timeout(self._timeout_s):
                audio = await self._fetcher.fetch(request.audio_url)
                return await self._transcribe(
                    request.request_id, audio, content_type, request.locale, request.phrase_hints
                )
        except TimeoutError as exc:
            logger.warning("stt_timeout requestId=%s timeoutSec=%.0f", request.request_id, self._timeout_s)
            raise AppError(ErrorCode.STT_FAILED, "STT 시간이 초과되었다") from exc

    async def transcribe_audio(
        self, request_id: UUID, audio: bytes, content_type: str, locale: str, phrase_hints: Sequence[str]
    ) -> TranscriptionResponse:
        """S3를 쓰지 않는 Spring이 저장한 녹음을 본문으로 보낼 때 쓴다."""
        self._stt.require_configured()
        content_type = self._content_type(content_type)
        if not audio:
            raise AppError(ErrorCode.INVALID_INPUT, "녹음 파일이 비어 있다")
        try:
            async with asyncio.timeout(self._timeout_s):
                return await self._transcribe(request_id, audio, content_type, locale, phrase_hints)
        except TimeoutError as exc:
            logger.warning("stt_timeout requestId=%s bytes=%d timeoutSec=%.0f", request_id, len(audio), self._timeout_s)
            raise AppError(ErrorCode.STT_FAILED, "STT 시간이 초과되었다") from exc

    def _content_type(self, value: str) -> str:
        # 녹음기는 "audio/webm;codecs=opus"처럼 코덱을 붙여 보낸다.
        content_type = value.split(";")[0].strip().lower()
        if content_type not in self._content_types:
            raise AppError(ErrorCode.INVALID_INPUT, "지원하지 않는 녹음 형식이다")
        return content_type

    async def _transcribe(
        self, request_id: UUID, audio: bytes, content_type: str, locale: str, phrase_hints: Sequence[str]
    ) -> TranscriptionResponse:
        result = await self._stt.transcribe(audio, content_type, locale, phrase_hints)
        logger.info(
            "stt_done requestId=%s bytes=%d durationSec=%.1f dropped=%d",
            request_id,
            len(audio),
            result.duration_sec,
            result.dropped,
        )
        return TranscriptionResponse(
            request_id=request_id,
            text=result.text,
            duration_sec=result.duration_sec,
            phrase_hints_applied=bool(phrase_hints),
        )
