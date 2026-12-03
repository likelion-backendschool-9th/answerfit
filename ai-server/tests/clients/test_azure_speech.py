import xml.etree.ElementTree as ET
from collections.abc import Callable
from typing import Any

import httpx2
import pytest

from app.clients.azure_speech import AzureSpeechClient, Transcription
from app.core.errors import AppError, ErrorCode

Handler = Callable[[httpx2.Request], httpx2.Response]


def azure(handler: Handler) -> AzureSpeechClient:
    return AzureSpeechClient(httpx2.AsyncClient(transport=httpx2.MockTransport(handler)), "azure-key", "koreacentral")


def stt_body(*texts: str) -> dict[str, Any]:
    return {"durationMilliseconds": 74200, "combinedPhrases": [{"text": text} for text in texts], "phrases": []}


async def transcribe(handler: Handler, hints: tuple[str, ...] = ()) -> Transcription:
    return await azure(handler).transcribe(b"AUDIO", "video/webm", "ko-KR", hints)


async def test_transcribe_sends_audio_and_definition() -> None:
    sent: list[httpx2.Request] = []

    def handler(request: httpx2.Request) -> httpx2.Response:
        sent.append(request)
        return httpx2.Response(200, json=stt_body("안녕하세요.", "반갑습니다."))

    assert await transcribe(handler, ("뮤텍스",)) == Transcription("안녕하세요. 반갑습니다.", 74.2)
    request = sent[0]
    assert request.url.host == "koreacentral.api.cognitive.microsoft.com"
    assert request.url.path == "/speechtotext/transcriptions:transcribe"
    assert request.url.params["api-version"] == "2025-10-15"
    assert request.headers["Ocp-Apim-Subscription-Key"] == "azure-key"
    content = request.content.decode()
    assert 'name="audio"' in content and "Content-Type: video/webm" in content and "AUDIO" in content
    assert '{"locales": ["ko-KR"], "phraseList": {"phrases": ["뮤텍스"]}}' in content


async def test_transcribe_without_hints_omits_phrase_list() -> None:
    def handler(request: httpx2.Request) -> httpx2.Response:
        assert "phraseList" not in request.content.decode()
        return httpx2.Response(200, json=stt_body("네"))

    await transcribe(handler)


@pytest.mark.parametrize("texts", [(), ("",), ("  ",)])
async def test_silence_is_empty_text(texts: tuple[str, ...]) -> None:
    assert (await transcribe(lambda _: httpx2.Response(200, json=stt_body(*texts)))).text == ""


@pytest.mark.parametrize(
    "response",
    [
        httpx2.Response(408),
        httpx2.Response(429),
        httpx2.Response(503),
        httpx2.Response(200, text="not json"),
        httpx2.Response(200, json={"durationMilliseconds": 1}),
        httpx2.Response(200, json={"combinedPhrases": []}),
        httpx2.Response(200, json=[]),
        httpx2.Response(200, json={"durationMilliseconds": 1, "combinedPhrases": [{"text": None}]}),
    ],
)
async def test_stt_failures(response: httpx2.Response) -> None:
    with pytest.raises(AppError) as caught:
        await transcribe(lambda _: response)
    assert caught.value.code is ErrorCode.STT_FAILED
    assert "원문" not in caught.value.message


@pytest.mark.parametrize("status", [400, 401, 403, 404])
async def test_stt_rejected_is_not_retryable(status: int, caplog: pytest.LogCaptureFixture) -> None:
    """키·리전 오류나 읽을 수 없는 녹음은 다시 보내도 같아서 STT_REJECTED(422)로 알린다."""
    body = {"error": {"code": "InvalidAudioFormat", "message": "원문"}}
    with caplog.at_level("WARNING"), pytest.raises(AppError) as caught:
        await transcribe(lambda _: httpx2.Response(status, json=body))
    assert caught.value.code is ErrorCode.STT_REJECTED
    assert ErrorCode.STT_REJECTED.http_status == 422
    assert f"status={status}" in caplog.text and "azureCode=InvalidAudioFormat" in caplog.text
    assert "원문" not in caplog.text and "원문" not in caught.value.message


async def test_tts_rejection_stays_tts_failed() -> None:
    with pytest.raises(AppError) as caught:
        await azure(lambda _: httpx2.Response(401)).synthesize("질문", "ko-KR-SunHiNeural")
    assert caught.value.code is ErrorCode.TTS_FAILED


async def test_connection_error() -> None:
    def refuse(_: httpx2.Request) -> httpx2.Response:
        raise httpx2.ConnectError("refused")

    with pytest.raises(AppError) as caught:
        await transcribe(refuse)
    assert caught.value.code is ErrorCode.STT_FAILED


async def test_synthesize_sets_rate() -> None:
    sent: list[httpx2.Request] = []

    def handler(request: httpx2.Request) -> httpx2.Response:
        sent.append(request)
        return httpx2.Response(200, content=b"MP3")

    await azure(handler).synthesize("질문 <1>", "ko-KR-SunHiNeural", "+15%")
    prosody = ET.fromstring(sent[0].content)[0][0]
    assert (prosody.tag, prosody.attrib["rate"], prosody.text) == (
        "{http://www.w3.org/2001/10/synthesis}prosody",
        "+15%",
        "질문 <1>",
    )


async def test_synthesize_escapes_text() -> None:
    sent: list[httpx2.Request] = []

    def handler(request: httpx2.Request) -> httpx2.Response:
        sent.append(request)
        return httpx2.Response(200, content=b"MP3")

    text = 'List<String> & "Map" </voice><voice name="other">주입</voice>'
    assert await azure(handler).synthesize(text, "ko-KR-SunHiNeural") == b"MP3"
    request = sent[0]
    assert str(request.url) == "https://koreacentral.tts.speech.microsoft.com/cognitiveservices/v1"
    assert request.headers["Content-Type"] == "application/ssml+xml"
    assert request.headers["X-Microsoft-OutputFormat"].endswith("mp3")
    speak = ET.fromstring(request.content)
    assert speak.attrib["{http://www.w3.org/XML/1998/namespace}lang"] == "ko-KR"
    assert len(speak) == 1
    assert (speak[0].attrib["name"], speak[0].text, len(speak[0])) == ("ko-KR-SunHiNeural", text, 0)


@pytest.mark.parametrize("response", [httpx2.Response(401), httpx2.Response(200, content=b"")])
async def test_tts_failures(response: httpx2.Response) -> None:
    with pytest.raises(AppError) as caught:
        await azure(lambda _: response).synthesize("질문", "ko-KR-SunHiNeural")
    assert caught.value.code is ErrorCode.TTS_FAILED
