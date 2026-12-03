"""Azure AI Speech REST 어댑터. TTS만 쓴다(STT는 Groq)."""

from typing import Any
from xml.sax.saxutils import escape, quoteattr

import httpx2

from app.core.errors import AppError, ErrorCode

_TTS_OUTPUT_FORMAT = "audio-24khz-48kbitrate-mono-mp3"


class AzureSpeechClient:
    """시간 제한은 부르는 서비스가 전체 흐름에 건다."""

    def __init__(self, http_client: httpx2.AsyncClient, key: str, region: str) -> None:
        self._http = http_client
        self._configured = bool(key and region)
        self._auth = {"Ocp-Apim-Subscription-Key": key}
        self._tts_url = f"https://{region}.tts.speech.microsoft.com/cognitiveservices/v1"

    def require_configured(self) -> None:
        if not self._configured:
            raise AppError(ErrorCode.SPEECH_NOT_CONFIGURED, "Azure Speech 키와 리전이 설정되지 않았다")

    async def synthesize(self, text: str, voice: str, rate: str | None = None) -> bytes:
        """voice는 "ko-KR-SunHiNeural"처럼 언어로 시작한다. rate는 SSML prosody 값("-15%")이고 None이면 기본 속도다."""
        lang = "-".join(voice.split("-")[:2])
        body = escape(text) if rate is None else f"<prosody rate={quoteattr(rate)}>{escape(text)}</prosody>"
        ssml = (
            f'<speak version="1.0" xmlns="http://www.w3.org/2001/10/synthesis" xml:lang={quoteattr(lang)}>'
            f"<voice name={quoteattr(voice)}>{body}</voice></speak>"
        )
        response = await self._post(
            self._tts_url,
            headers={
                **self._auth,
                "Content-Type": "application/ssml+xml",
                "X-Microsoft-OutputFormat": _TTS_OUTPUT_FORMAT,
                "User-Agent": "ai-server",
            },
            content=ssml.encode("utf-8"),
        )
        if not response.content:
            raise AppError(ErrorCode.TTS_FAILED, "Azure TTS가 빈 음성을 돌려줬다")
        return response.content

    async def _post(self, url: str, **kwargs: Any) -> httpx2.Response:
        try:
            response = await self._http.post(url, **kwargs)
        except httpx2.HTTPError as exc:
            raise AppError(ErrorCode.TTS_FAILED, "Azure Speech에 연결하지 못했다") from exc
        if response.status_code != 200:
            raise AppError(ErrorCode.TTS_FAILED, f"Azure Speech 오류(HTTP {response.status_code})")
        return response
