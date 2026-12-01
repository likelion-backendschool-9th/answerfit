"""녹음 파일을 내려받아 텍스트로 바꾼다. 원문을 그대로 돌려주고 용어 정규화는 판정할 때 한다."""

import asyncio
import logging
from collections.abc import Collection

from app.clients.audio_fetcher import AudioFetcher
from app.clients.azure_speech import AzureSpeechClient
from app.core.errors import AppError, ErrorCode
from app.schemas.speech import TranscriptionRequest, TranscriptionResponse

logger = logging.getLogger(__name__)


class SttService:
    def __init__(
        self, fetcher: AudioFetcher, azure: AzureSpeechClient, content_types: Collection[str], timeout_s: float
    ) -> None:
        self._fetcher = fetcher
        self._azure = azure
        self._content_types = content_types
        self._timeout_s = timeout_s

    async def transcribe(self, request: TranscriptionRequest) -> TranscriptionResponse:
        # 녹음기는 "audio/webm;codecs=opus"처럼 코덱을 붙여 보낸다.
        content_type = request.content_type.split(";")[0].strip().lower()
        if content_type not in self._content_types:
            raise AppError(ErrorCode.INVALID_INPUT, "지원하지 않는 녹음 형식이다")
        try:
            async with asyncio.timeout(self._timeout_s):
                audio = await self._fetcher.fetch(request.audio_url)
                result = await self._azure.transcribe(audio, content_type, request.locale, request.phrase_hints)
        except TimeoutError as exc:
            raise AppError(ErrorCode.STT_FAILED, "STT 시간이 초과되었다") from exc
        logger.info(
            "stt_done requestId=%s bytes=%d durationSec=%.1f", request.request_id, len(audio), result.duration_sec
        )
        return TranscriptionResponse(
            request_id=request.request_id,
            text=result.text,
            duration_sec=result.duration_sec,
            phrase_hints_applied=bool(request.phrase_hints),
        )
