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
    result = await transcribe(lambda _: httpx2.Response(200, json=body))
    assert result == Transcription("네.", 9.5)
    assert result.dropped == 1


async def test_keeps_quiet_real_answer_even_if_silence_is_likely() -> None:
    """무음 확률만 높고 확신도가 괜찮은 실제 답(작게 말한 답)은 버리지 않는다."""
    body = {
        "segments": [segment(" 트랜잭션 격리 수준은", 0.72, -0.4), segment(" 네 단계가 있습니다.", 0.65, -0.5, 4.0)]
    }
    result = await transcribe(lambda _: httpx2.Response(200, json=body))
    assert result == Transcription("트랜잭션 격리 수준은 네 단계가 있습니다.", 4.0)
    assert result.dropped == 0


@pytest.mark.parametrize(
    "made_up",
    [segment(" 시청해 주셔서 감사합니다!", 0.8, -0.3), segment(" 음 그러니까", 0.7, -1.2)],
)
async def test_drops_known_hallucination_or_low_confidence_silence(made_up: dict[str, Any]) -> None:
    body = {"segments": [segment(" 네.", 0.1, -0.4), made_up]}
    assert (await transcribe(lambda _: httpx2.Response(200, json=body))).text == "네."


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


@pytest.mark.parametrize("status", [400, 404, 413])
async def test_rejected_is_not_retryable(status: int, caplog: pytest.LogCaptureFixture) -> None:
    """읽을 수 없는 녹음은 다시 보내도 같아서 STT_REJECTED(422)로 알린다."""
    body = {"error": {"message": "원문", "type": "invalid_request_error"}}
    with caplog.at_level("WARNING"), pytest.raises(AppError) as caught:
        await transcribe(lambda _: httpx2.Response(status, json=body))
    assert caught.value.code is ErrorCode.STT_REJECTED
    assert f"status={status}" in caplog.text and "type=invalid_request_error" in caplog.text
    assert "원문" not in caplog.text and "원문" not in caught.value.message


@pytest.mark.parametrize("status", [401, 403])
async def test_rejected_key_is_config_error_logged_as_error(status: int, caplog: pytest.LogCaptureFixture) -> None:
    """키가 틀리거나 만료되면 모든 답이 비므로 녹음 거절과 나눠 설정 오류로 알리고 ERROR로 남긴다."""
    body = {"error": {"message": "원문", "code": "invalid_api_key"}}
    with caplog.at_level("WARNING"), pytest.raises(AppError) as caught:
        await transcribe(lambda _: httpx2.Response(status, json=body))
    assert caught.value.code is ErrorCode.SPEECH_NOT_CONFIGURED
    assert [record.levelname for record in caplog.records] == ["ERROR"]
    assert "type=invalid_api_key" in caplog.text and "원문" not in caplog.text


async def test_prompt_rejected_retries_once_without_hints() -> None:
    """한국어 용어가 prompt 한도를 넘어 400이 나도 힌트 없이 다시 보내 답을 살린다."""
    sent: list[str] = []

    def handler(request: httpx2.Request) -> httpx2.Response:
        sent.append(request.content.decode())
        if 'name="prompt"' in sent[-1]:
            return httpx2.Response(400, json={"error": {"type": "invalid_request_error"}})
        return httpx2.Response(200, json={"text": "뮤텍스는 락입니다", "duration": 3})

    assert (await transcribe(handler, ("뮤텍스",))).text == "뮤텍스는 락입니다"
    assert len(sent) == 2 and 'name="prompt"' not in sent[1]


async def test_bad_request_without_hints_is_not_resent() -> None:
    calls: list[int] = []

    def handler(_: httpx2.Request) -> httpx2.Response:
        calls.append(1)
        return httpx2.Response(400, json={"error": {"type": "invalid_request_error"}})

    with pytest.raises(AppError) as caught:
        await transcribe(handler)
    assert caught.value.code is ErrorCode.STT_REJECTED and len(calls) == 1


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
