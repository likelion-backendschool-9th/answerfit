from collections.abc import Callable
from typing import Any

import httpx2
import pytest

from app.clients.groq_stt import GroqSttClient, Transcription
from app.core.errors import AppError, ErrorCode

Handler = Callable[[httpx2.Request], httpx2.Response]


def segment(text: str, no_speech_prob: float = 0.01, avg_logprob: float = -0.2, end: float = 1.0) -> dict[str, Any]:
    return {"text": text, "no_speech_prob": no_speech_prob, "avg_logprob": avg_logprob, "end": end}


async def transcribe(handler: Handler, hints: tuple[str, ...] = (), content_type: str = "video/webm") -> Transcription:
    client = GroqSttClient(httpx2.AsyncClient(transport=httpx2.MockTransport(handler)), "groq-key", "whisper-large-v3")
    return await client.transcribe(b"AUDIO", content_type, "ko-KR", hints)


async def test_sends_audio_model_language_and_hints() -> None:
    sent: list[httpx2.Request] = []

    def handler(request: httpx2.Request) -> httpx2.Response:
        sent.append(request)
        return httpx2.Response(200, json={"text": " 안녕하세요.  반갑습니다.", "duration": 74.2})

    assert await transcribe(handler, ("뮤텍스", "B+Tree")) == Transcription("안녕하세요. 반갑습니다.", 74.2)
    request = sent[0]
    assert str(request.url) == "https://api.groq.com/openai/v1/audio/transcriptions"
    assert request.headers["Authorization"] == "Bearer groq-key"
    content = request.content.decode()
    assert 'filename="audio.webm"' in content and "Content-Type: video/webm" in content and "AUDIO" in content
    for name, value in [
        ("model", "whisper-large-v3"),
        ("language", "ko"),
        ("response_format", "verbose_json"),
        ("prompt", "뮤텍스, B+Tree"),
    ]:
        assert f'name="{name}"\r\n\r\n{value}\r\n' in content


async def test_hints_are_optional_and_cut_whole_within_limit() -> None:
    sent: list[str] = []

    def handler(request: httpx2.Request) -> httpx2.Response:
        sent.append(request.content.decode())
        return httpx2.Response(200, json={"text": "네", "duration": 1})

    await transcribe(handler)
    await transcribe(handler, ("가" * 50,) * 5, "audio/mpeg")
    assert 'name="prompt"' not in sent[0]
    assert f'name="prompt"\r\n\r\n{", ".join(["가" * 50] * 3)}\r\n' in sent[1]
    assert 'filename="audio.mp3"' in sent[1]


async def test_drops_segments_whisper_made_up_in_silence() -> None:
    body = {
        "text": "네. 감사합니다.",
        # Groq가 무음 5초에 실제로 준 값(no_speech_prob 0.70, avg_logprob -0.31)과 짧은 답 "네."의 값(0.115)
        "segments": [segment(" 네.", 0.115, -0.48), segment(" 감사합니다.", 0.7006836, -0.31, 9.5)],
    }
    assert await transcribe(lambda _: httpx2.Response(200, json=body)) == Transcription("네.", 9.5)


@pytest.mark.parametrize("body", [{"text": "", "duration": 0}, {"text": "  ", "segments": []}])
async def test_silence_is_empty_text(body: dict[str, Any]) -> None:
    assert (await transcribe(lambda _: httpx2.Response(200, json=body))).text == ""


@pytest.mark.parametrize(
    "response",
    [
        httpx2.Response(408),
        httpx2.Response(429),
        httpx2.Response(503),
        httpx2.Response(200, text="not json"),
        httpx2.Response(200, json={"duration": 1}),
        httpx2.Response(200, json=[]),
        httpx2.Response(200, json={"segments": [{"text": "a"}]}),
    ],
)
async def test_failures(response: httpx2.Response) -> None:
    with pytest.raises(AppError) as caught:
        await transcribe(lambda _: response)
    assert caught.value.code is ErrorCode.STT_FAILED
    assert "원문" not in caught.value.message


@pytest.mark.parametrize("status", [400, 401, 403, 404, 413])
async def test_rejected_is_not_retryable(status: int, caplog: pytest.LogCaptureFixture) -> None:
    """키 오류나 읽을 수 없는 녹음은 다시 보내도 같아서 STT_REJECTED(422)로 알린다."""
    body = {"error": {"message": "원문", "type": "invalid_request_error"}}
    with caplog.at_level("WARNING"), pytest.raises(AppError) as caught:
        await transcribe(lambda _: httpx2.Response(status, json=body))
    assert caught.value.code is ErrorCode.STT_REJECTED
    assert f"status={status}" in caplog.text and "type=invalid_request_error" in caplog.text
    assert "원문" not in caplog.text and "원문" not in caught.value.message


async def test_connection_error() -> None:
    def refuse(_: httpx2.Request) -> httpx2.Response:
        raise httpx2.ConnectError("refused")

    with pytest.raises(AppError) as caught:
        await transcribe(refuse)
    assert caught.value.code is ErrorCode.STT_FAILED


def test_requires_key() -> None:
    with pytest.raises(AppError) as caught:
        GroqSttClient(httpx2.AsyncClient(), "", "whisper-large-v3").require_configured()
    assert caught.value.code is ErrorCode.SPEECH_NOT_CONFIGURED
