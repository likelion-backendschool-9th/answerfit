import xml.etree.ElementTree as ET
from collections.abc import Callable

import httpx2
import pytest

from app.clients.azure_speech import AzureSpeechClient
from app.core.errors import AppError, ErrorCode

Handler = Callable[[httpx2.Request], httpx2.Response]


def azure(handler: Handler) -> AzureSpeechClient:
    return AzureSpeechClient(httpx2.AsyncClient(transport=httpx2.MockTransport(handler)), "azure-key", "koreacentral")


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
