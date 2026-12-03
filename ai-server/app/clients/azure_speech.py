"""Azure AI Speech REST 어댑터. STT는 빠른 전사, TTS는 SSML 합성을 쓴다."""

import json
import logging
from collections.abc import Sequence
from dataclasses import dataclass
from typing import Any
from xml.sax.saxutils import escape, quoteattr

import httpx2

from app.core.errors import AppError, ErrorCode

logger = logging.getLogger(__name__)

# 구문 목록(phraseList)은 이 버전부터 지원한다.
_STT_API_VERSION = "2025-10-15"
_TTS_OUTPUT_FORMAT = "audio-24khz-48kbitrate-mono-mp3"
# 이 응답은 잠시 뒤 다시 보내면 성공할 수 있다. 나머지 4xx는 키·리전·녹음 문제라 다시 보내도 같다.
_TRANSIENT = frozenset({408, 429})


@dataclass(frozen=True)
class Transcription:
    text: str
    duration_sec: float


class AzureSpeechClient:
    """시간 제한은 부르는 서비스가 전체 흐름에 건다."""

    def __init__(self, http_client: httpx2.AsyncClient, key: str, region: str) -> None:
        self._http = http_client
        self._configured = bool(key and region)
        self._auth = {"Ocp-Apim-Subscription-Key": key}
        self._stt_url = f"https://{region}.api.cognitive.microsoft.com/speechtotext/transcriptions:transcribe"
        self._tts_url = f"https://{region}.tts.speech.microsoft.com/cognitiveservices/v1"

    def require_configured(self) -> None:
        if not self._configured:
            logger.warning("azure_speech_not_configured")
            raise AppError(ErrorCode.SPEECH_NOT_CONFIGURED, "Azure Speech 키와 리전이 설정되지 않았다")

    async def transcribe(
        self, audio: bytes, content_type: str, locale: str, phrase_hints: Sequence[str]
    ) -> Transcription:
        definition: dict[str, Any] = {"locales": [locale]}
        if phrase_hints:
            definition["phraseList"] = {"phrases": list(phrase_hints)}
        response = await self._post(
            ErrorCode.STT_FAILED,
            self._stt_url,
            rejected=ErrorCode.STT_REJECTED,
            params={"api-version": _STT_API_VERSION},
            headers=self._auth,
            files={"audio": ("audio", audio, content_type)},
            data={"definition": json.dumps(definition, ensure_ascii=False)},
        )
        try:
            body = response.json()
            text = " ".join(phrase["text"] for phrase in body["combinedPhrases"]).strip()
            return Transcription(text, body["durationMilliseconds"] / 1000)
        except (ValueError, KeyError, TypeError) as exc:
            raise AppError(ErrorCode.STT_FAILED, "Azure STT 응답을 읽지 못했다") from exc

    async def synthesize(self, text: str, voice: str, rate: str | None = None) -> bytes:
        """voice는 "ko-KR-SunHiNeural"처럼 언어로 시작한다. rate는 SSML prosody 값("-15%")이고 None이면 기본 속도다."""
        lang = "-".join(voice.split("-")[:2])
        body = escape(text) if rate is None else f"<prosody rate={quoteattr(rate)}>{escape(text)}</prosody>"
        ssml = (
            f'<speak version="1.0" xmlns="http://www.w3.org/2001/10/synthesis" xml:lang={quoteattr(lang)}>'
            f"<voice name={quoteattr(voice)}>{body}</voice></speak>"
        )
        response = await self._post(
            ErrorCode.TTS_FAILED,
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

    async def _post(
        self, code: ErrorCode, url: str, *, rejected: ErrorCode | None = None, **kwargs: Any
    ) -> httpx2.Response:
        """rejected를 주면 다시 보내도 같은 거절(408·429를 뺀 4xx)을 그 코드로 알린다."""
        try:
            response = await self._http.post(url, **kwargs)
        except httpx2.HTTPError as exc:
            logger.warning("azure_speech_unreachable kind=%s error=%s", code, type(exc).__name__)
            raise AppError(code, "Azure Speech에 연결하지 못했다") from exc
        status = response.status_code
        if status != 200:
            # 원인을 찾을 수 있게 상태와 Azure 오류 코드만 남긴다. 본문에는 요청 내용이 섞일 수 있다.
            logger.warning("azure_speech_error kind=%s status=%d azureCode=%s", code, status, _azure_code(response))
            denied = rejected is not None and 400 <= status < 500 and status not in _TRANSIENT
            raise AppError(rejected if denied and rejected else code, f"Azure Speech 오류(HTTP {status})")
        return response


def _azure_code(response: httpx2.Response) -> str:
    """Azure 오류 본문의 code(예: InvalidAudioFormat). 없으면 하이픈."""
    try:
        body = response.json()
    except ValueError:
        return "-"
    error = body.get("error", body) if isinstance(body, dict) else None
    code = error.get("code") if isinstance(error, dict) else None
    return code if isinstance(code, str) and len(code) <= 64 else "-"
