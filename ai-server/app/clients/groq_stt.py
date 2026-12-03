"""Groq Whisper STT 어댑터. OpenAI 호환 전사 API를 쓴다."""

import logging
import re
from collections.abc import Sequence
from dataclasses import dataclass, field
from typing import Any

import httpx2

from app.core.errors import AppError, ErrorCode

logger = logging.getLogger(__name__)

_URL = "https://api.groq.com/openai/v1/audio/transcriptions"
# 이 응답은 잠시 뒤 다시 보내면 성공할 수 있다. 나머지 4xx는 키·녹음 문제라 다시 보내도 같다.
_TRANSIENT = frozenset({408, 429})
# 키가 틀리거나 만료됐다. 녹음 문제가 아니라 모든 답이 비게 되므로 설정 문제로 알리고 ERROR로 남긴다.
_AUTH = frozenset({401, 403})
# Groq는 파일 이름의 확장자로 형식을 가린다.
_EXTENSIONS = {
    "audio/webm": "webm",
    "video/webm": "webm",
    "audio/ogg": "ogg",
    "audio/wav": "wav",
    "audio/mpeg": "mp3",
    "audio/flac": "flac",
}
# prompt는 224토큰까지다. 한국어는 한 글자가 한 토큰 가까이 되므로 글자 수로 넉넉히 줄인다.
_MAX_PROMPT_CHARS = 200
# 무음에서 지어낸 문장("감사합니다")을 버린다. 실제로 재 보니 무음은 0.70, 짧은 실제 답("네.")도 0.12 이하였다.
# Whisper 원본은 avg_logprob < -1도 함께 보지만, 무음 환각의 확신도가 -0.31이라 그 조건이면 걸러지지 않는다.
# 무음 확률만으로 버리면 작게 말한 실제 답도 빠질 수 있다.
# 그래서 확신도가 낮거나 Whisper가 무음에서 자주 지어내는 문장일 때만 버린다.
_NO_SPEECH_PROB = 0.6
_LOW_LOGPROB = -1.0
_HALLUCINATIONS = frozenset(
    {"감사합니다", "시청해주셔서감사합니다", "시청해주셔서고맙습니다", "구독과좋아요부탁드립니다", "다음영상에서만나요"}
)
_NOT_WORD = re.compile(r"[\s.,!?~…·]+")


@dataclass(frozen=True)
class Transcription:
    text: str
    duration_sec: float
    # 무음에서 지어낸 것으로 보고 버린 구간 수. 로그로 운영에서 확인한다
    dropped: int = field(default=0, compare=False)


class GroqSttClient:
    """시간 제한은 부르는 서비스가 전체 흐름에 건다."""

    def __init__(self, http_client: httpx2.AsyncClient, key: str, model: str) -> None:
        self._http = http_client
        self._key = key
        self._model = model

    def require_configured(self) -> None:
        if not self._key:
            logger.warning("groq_stt_not_configured")
            raise AppError(ErrorCode.SPEECH_NOT_CONFIGURED, "Groq API 키가 설정되지 않았다")

    async def transcribe(
        self, audio: bytes, content_type: str, locale: str, phrase_hints: Sequence[str]
    ) -> Transcription:
        data = {
            "model": self._model,
            # "ko-KR" → ISO-639-1 "ko"
            "language": locale.split("-")[0].lower(),
            "response_format": "verbose_json",
            "temperature": "0",
        }
        prompt = _prompt(phrase_hints)
        if prompt:
            data["prompt"] = prompt
        response = await self._post(audio, content_type, data)
        if response.status_code == 400 and prompt:
            # 한국어 용어는 글자 수보다 토큰이 많을 수 있어 prompt 한도(224토큰)를 넘으면 거절될 수 있다.
            # 용어 힌트 때문에 답을 잃지 않도록 힌트 없이 한 번 더 보낸다.
            logger.warning("groq_stt_retry_without_prompt type=%s", _error_type(response))
            del data["prompt"]
            response = await self._post(audio, content_type, data)
        status = response.status_code
        if status in _AUTH:
            logger.error("groq_stt_auth_failed status=%d type=%s", status, _error_type(response))
            raise AppError(ErrorCode.SPEECH_NOT_CONFIGURED, f"Groq API 키가 거절됐다(HTTP {status})")
        if status != 200:
            # 원인을 찾을 수 있게 상태와 오류 종류만 남긴다. 본문 message에는 요청 내용이 섞일 수 있다.
            logger.warning("groq_stt_error status=%d type=%s", status, _error_type(response))
            rejected = 400 <= status < 500 and status not in _TRANSIENT
            raise AppError(
                ErrorCode.STT_REJECTED if rejected else ErrorCode.STT_FAILED, f"Groq STT 오류(HTTP {status})"
            )
        try:
            return _read(response.json())
        except (ValueError, KeyError, TypeError, AttributeError) as exc:
            raise AppError(ErrorCode.STT_FAILED, "Groq STT 응답을 읽지 못했다") from exc

    async def _post(self, audio: bytes, content_type: str, data: dict[str, str]) -> httpx2.Response:
        extension = _EXTENSIONS.get(content_type, "webm")
        try:
            return await self._http.post(
                _URL,
                headers={"Authorization": f"Bearer {self._key}"},
                files={"file": (f"audio.{extension}", audio, content_type)},
                data=data,
            )
        except httpx2.HTTPError as exc:
            logger.warning("groq_stt_unreachable error=%s", type(exc).__name__)
            raise AppError(ErrorCode.STT_FAILED, "Groq에 연결하지 못했다") from exc


def _error_type(response: httpx2.Response) -> str:
    """Groq 오류 본문의 error.code나 error.type(예: invalid_request_error). 없으면 하이픈."""
    try:
        error = response.json().get("error")
    except (ValueError, AttributeError):
        return "-"
    value = (error.get("code") or error.get("type")) if isinstance(error, dict) else None
    return value if isinstance(value, str) and len(value) <= 64 else "-"


def _prompt(phrase_hints: Sequence[str]) -> str:
    """앞에서부터 한도 안에 드는 용어만 넣는다. 용어를 중간에서 자르지 않는다."""
    prompt = ""
    for hint in phrase_hints:
        candidate = f"{prompt}, {hint}" if prompt else hint
        if len(candidate) > _MAX_PROMPT_CHARS:
            break
        prompt = candidate
    return prompt


def _read(body: dict[str, Any]) -> Transcription:
    segments: list[dict[str, Any]] | None = body.get("segments")
    dropped = 0
    if segments is None:
        text = str(body["text"])
    else:
        spoken = [segment["text"] for segment in segments if not _made_up(segment)]
        dropped = len(segments) - len(spoken)
        text = "".join(spoken)
    duration = body.get("duration")
    if not isinstance(duration, int | float):
        duration = segments[-1]["end"] if segments else 0.0
    return Transcription(" ".join(text.split()), float(duration), dropped)


def _made_up(segment: dict[str, Any]) -> bool:
    """무음일 확률이 높으면서, 확신도가 낮거나 무음에서 자주 지어내는 문장이면 지어낸 구간으로 본다."""
    if segment["no_speech_prob"] <= _NO_SPEECH_PROB:
        return False
    if float(segment.get("avg_logprob", 0.0)) < _LOW_LOGPROB:
        return True
    return _NOT_WORD.sub("", str(segment["text"])) in _HALLUCINATIONS
