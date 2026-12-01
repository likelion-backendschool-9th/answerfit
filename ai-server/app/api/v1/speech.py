"""STT·TTS."""

from fastapi import APIRouter, Request, Response

from app.schemas.speech import SpeechSynthesisRequest, TranscriptionRequest, TranscriptionResponse
from app.services.speech.stt_service import SttService
from app.services.speech.tts_service import TtsService

router = APIRouter()


@router.post("/transcriptions")
async def transcribe(body: TranscriptionRequest, request: Request) -> TranscriptionResponse:
    service: SttService = request.app.state.stt_service
    return await service.transcribe(body)


@router.post("/speech-syntheses")
async def synthesize(body: SpeechSynthesisRequest, request: Request) -> Response:
    """본문이 음성이라 requestId는 헤더로 돌려준다."""
    service: TtsService = request.app.state.tts_service
    audio = await service.synthesize(body)
    return Response(audio, media_type="audio/mpeg", headers={"X-Request-Id": str(body.request_id)})
