"""질문 문장을 음성으로 바꾼다. 캐시는 Spring이 한다."""

import asyncio
import logging
from collections.abc import Collection

from app.clients.edge_speech import EdgeSpeechClient
from app.core.errors import AppError, ErrorCode
from app.schemas.speech import SpeechSynthesisRequest

logger = logging.getLogger(__name__)


# 느리게·빠르게는 한국어 질문이 어색하지 않은 만큼만 바꾼다.
_RATES: dict[str, str | None] = {"slow": "-15%", "normal": None, "fast": "+15%"}


class TtsService:
    def __init__(self, client: EdgeSpeechClient, voices: Collection[str], timeout_s: float) -> None:
        self._client = client
        self._voices = voices
        self._timeout_s = timeout_s

    async def synthesize(self, request: SpeechSynthesisRequest) -> bytes:
        if request.voice not in self._voices:
            raise AppError(ErrorCode.INVALID_INPUT, "허용하지 않은 음성이다")
        try:
            async with asyncio.timeout(self._timeout_s):
                audio = await self._client.synthesize(request.text, request.voice, _RATES[request.rate])
        except TimeoutError as exc:
            raise AppError(ErrorCode.TTS_FAILED, "TTS 시간이 초과되었다") from exc
        logger.info("tts_done requestId=%s bytes=%d", request.request_id, len(audio))
        return audio
