"""Edge 브라우저 "소리 내어 읽기" TTS 어댑터. 키가 필요 없고 Azure 신경망 음성과 같은 목소리를 낸다.

공식 API가 아니라 Microsoft가 언제든 막을 수 있다. 실패하면 화면이 브라우저 음성으로 대신 읽는다.
"""

import logging

import aiohttp
import edge_tts
from edge_tts.exceptions import EdgeTTSException

from app.core.errors import AppError, ErrorCode

logger = logging.getLogger(__name__)


class EdgeSpeechClient:
    """시간 제한은 부르는 서비스가 전체 흐름에 건다. 출력은 24kHz 48kbps mono mp3다."""

    async def synthesize(self, text: str, voice: str, rate: str | None = None) -> bytes:
        """voice는 "ko-KR-SunHiNeural" 같은 음성 이름, rate는 "-15%" 같은 값이고 None이면 기본 속도다."""
        audio = bytearray()
        try:
            communicate = edge_tts.Communicate(text, voice, rate=rate or "+0%")
            async for chunk in communicate.stream():
                if chunk["type"] == "audio":
                    audio += chunk.get("data", b"")
        except (EdgeTTSException, aiohttp.ClientError, ValueError) as exc:
            logger.warning("edge_tts_failed error=%s", type(exc).__name__)
            raise AppError(ErrorCode.TTS_FAILED, "Edge TTS가 음성을 만들지 못했다") from exc
        if not audio:
            raise AppError(ErrorCode.TTS_FAILED, "Edge TTS가 빈 음성을 돌려줬다")
        return bytes(audio)
