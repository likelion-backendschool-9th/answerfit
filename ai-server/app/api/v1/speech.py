"""STT·TTS."""

from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, FastAPI, Query, Request, Response

from app.api.deps import Deps
from app.clients.audio_fetcher import AudioFetcher
from app.clients.azure_speech import AzureSpeechClient
from app.clients.groq_stt import GroqSttClient
from app.core.errors import AppError, ErrorCode
from app.schemas.speech import (
    MAX_PHRASE_HINT_LENGTH,
    MAX_PHRASE_HINTS,
    SpeechSynthesisRequest,
    TranscriptionRequest,
    TranscriptionResponse,
)
from app.services.speech.stt_service import SttService
from app.services.speech.tts_service import TtsService

router = APIRouter()


def install(app: FastAPI, deps: Deps) -> None:
    settings = deps.settings
    azure = AzureSpeechClient(
        deps.http_client, settings.azure_speech_key.get_secret_value(), settings.azure_speech_region
    )
    fetcher = AudioFetcher(deps.http_client, settings.audio_max_bytes, settings.audio_fetch_timeout_s)
    groq = GroqSttClient(deps.http_client, settings.groq_api_key.get_secret_value(), settings.groq_stt_model)
    app.state.stt_service = SttService(fetcher, groq, settings.stt_content_type_names, settings.stt_timeout_s)
    app.state.tts_service = TtsService(azure, settings.tts_voice_names, settings.tts_timeout_s)


@router.post("/transcriptions")
async def transcribe(body: TranscriptionRequest, request: Request) -> TranscriptionResponse:
    service: SttService = request.app.state.stt_service
    return await service.transcribe(body)


@router.post("/transcriptions/upload")
async def transcribe_upload(
    request: Request,
    request_id: Annotated[UUID, Query(alias="requestId")],
    locale: Annotated[str, Query(min_length=1)],
    phrase_hints: Annotated[list[str], Query(alias="phraseHints", max_length=MAX_PHRASE_HINTS)] = [],  # noqa: B006
) -> TranscriptionResponse:
    """녹음 파일을 본문으로 받는다. 형식은 Content-Type 헤더로 알린다. phraseHints는 인식을 돕는 용어다."""
    if any(not hint or len(hint) > MAX_PHRASE_HINT_LENGTH for hint in phrase_hints):
        raise AppError(ErrorCode.INVALID_INPUT, f"phraseHints는 1~{MAX_PHRASE_HINT_LENGTH}자여야 한다")
    limit: int = request.app.state.settings.audio_max_bytes
    # 다 읽기 전에 크기로 막는다. 길이를 알리지 않는 요청은 받지 않는다.
    length = request.headers.get("content-length", "")
    if not length.isdigit():
        raise AppError(ErrorCode.INVALID_INPUT, "녹음 파일의 길이(Content-Length)가 필요하다")
    if int(length) > limit:
        raise AppError(ErrorCode.INVALID_INPUT, f"녹음 파일이 {limit}바이트를 넘는다")
    audio = await request.body()
    service: SttService = request.app.state.stt_service
    content_type = request.headers.get("content-type", "")
    return await service.transcribe_audio(request_id, audio, content_type, locale, phrase_hints)


@router.post("/speech-syntheses")
async def synthesize(body: SpeechSynthesisRequest, request: Request) -> Response:
    """본문이 음성이라 requestId는 헤더로 돌려준다."""
    service: TtsService = request.app.state.tts_service
    audio = await service.synthesize(body)
    return Response(audio, media_type="audio/mpeg", headers={"X-Request-Id": str(body.request_id)})
