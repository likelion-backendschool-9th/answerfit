"""라우터부터 가짜 HTTP 응답까지 이어서 확인한다."""

import asyncio
import json
import logging
from collections.abc import Callable
from typing import Any

import httpx2
import pytest
from fastapi.testclient import TestClient
from pydantic import SecretStr

from app.clients.audio_fetcher import AudioFetcher
from app.clients.azure_speech import AzureSpeechClient
from app.clients.embedding_client import EmbeddingClient
from app.clients.groq_stt import GroqSttClient
from app.main import create_app
from app.services.embedding_service import EmbeddingService
from app.services.speech.stt_service import SttService
from app.services.speech.tts_service import TtsService
from tests.fakes import EMBEDDING, INTERNAL_TOKEN, PROVIDER_MODELS, make_settings

REQUEST_ID = "0b0f7f0e-6a3c-4f5e-9d0e-0c8a0f5b1a11"
STT = {
    "requestId": REQUEST_ID,
    "audioUrl": "https://bucket.s3.ap-northeast-2.amazonaws.com/a.webm?X-Amz-Signature=secret",
    "contentType": "video/webm;codecs=vp8,opus",
    "locale": "ko-KR",
    "phraseHints": ["뮤텍스"],
}
TTS = {"requestId": REQUEST_ID, "text": "자기소개를 해 주세요.", "voice": "ko-KR-InJoonNeural"}
EMBED = {"requestId": REQUEST_ID, "texts": ["가", "나"], "purpose": "MODEL_ANSWER"}


def handle(request: httpx2.Request) -> httpx2.Response:
    if request.method == "GET":
        return httpx2.Response(200, content=b"AUDIO")
    if "transcriptions" in request.url.path:
        assert "Content-Type: video/webm\r\n" in request.content.decode()
        return httpx2.Response(200, json={"text": " 답변 원문", "duration": 1.5})
    if "tts" in str(request.url.host):
        return httpx2.Response(200, content=b"MP3")
    return embedding_response([(1, [0.3, 0.4]), (0, [0.1, 0.2])])


def embedding_response(items: list[tuple[int, list[float]]]) -> httpx2.Response:
    data = [{"object": "embedding", "index": index, "embedding": vector} for index, vector in items]
    usage = {"prompt_tokens": 1, "total_tokens": 1}
    return httpx2.Response(200, json={"object": "list", "data": data, "model": "actual-embedding", "usage": usage})


def make_client(handler: Callable[[httpx2.Request], Any] = handle, timeout_s: float = 5) -> TestClient:
    settings = make_settings()
    app = create_app(settings, PROVIDER_MODELS, EMBEDDING)
    http_client = httpx2.AsyncClient(transport=httpx2.MockTransport(handler), timeout=None)
    azure = AzureSpeechClient(http_client, "key", "koreacentral")
    fetcher = AudioFetcher(http_client, settings.audio_max_bytes, settings.audio_fetch_timeout_s)
    groq = GroqSttClient(http_client, "key", "whisper-large-v3")
    app.state.stt_service = SttService(fetcher, groq, settings.stt_content_type_names, timeout_s)
    app.state.tts_service = TtsService(azure, settings.tts_voice_names, timeout_s)
    app.state.embedding_service = EmbeddingService(EmbeddingClient("key", "model", timeout_s, http_client))
    return TestClient(app)


def post(client: TestClient, path: str, body: dict[str, Any], token: str = INTERNAL_TOKEN) -> httpx2.Response:
    return client.post(f"/internal/v1/{path}", json=body, headers={"X-Internal-Token": token})


@pytest.mark.parametrize(("path", "body"), [("transcriptions", STT), ("speech-syntheses", TTS), ("embeddings", EMBED)])
def test_needs_internal_token(path: str, body: dict[str, Any]) -> None:
    assert post(make_client(), path, body, "wrong").status_code == 401


def test_transcription(caplog: pytest.LogCaptureFixture) -> None:
    caplog.set_level(logging.DEBUG)
    response = post(make_client(), "transcriptions", STT)
    assert response.status_code == 200
    assert response.json() == {
        "requestId": REQUEST_ID,
        "text": "답변 원문",
        "durationSec": 1.5,
        "phraseHintsApplied": True,
    }
    app_logs = "\n".join(record.getMessage() for record in caplog.records if record.name.startswith("app."))
    assert REQUEST_ID in app_logs
    assert "답변 원문" not in caplog.text


def test_transcription_without_hints() -> None:
    body = {key: value for key, value in STT.items() if key != "phraseHints"}
    assert post(make_client(), "transcriptions", body).json()["phraseHintsApplied"] is False


@pytest.mark.parametrize(
    "change",
    [
        {"contentType": "text/html"},
        {"contentType": "video/mp4"},
        {"audioUrl": "https://evil.com/a"},
        {"audioUrl": ""},
        {"locale": ""},
        {"requestId": "not-a-uuid"},
    ],
)
def test_invalid_transcription_request(change: dict[str, Any]) -> None:
    response = post(make_client(), "transcriptions", {**STT, **change})
    assert (response.status_code, response.json()["code"]) == (400, "INVALID_INPUT")


async def slow(_: httpx2.Request) -> httpx2.Response:
    await asyncio.sleep(5)
    return httpx2.Response(200)


async def slow_stt(request: httpx2.Request) -> httpx2.Response:
    return handle(request) if request.method == "GET" else await slow(request)


@pytest.mark.parametrize(
    ("path", "body", "handler", "code"),
    [
        ("transcriptions", STT, slow_stt, "STT_FAILED"),
        ("speech-syntheses", TTS, slow, "TTS_FAILED"),
        ("embeddings", EMBED, slow, "EMBEDDING_FAILED"),
    ],
)
def test_timeouts(path: str, body: dict[str, Any], handler: Callable[[httpx2.Request], Any], code: str) -> None:
    response = post(make_client(handler, timeout_s=0.05), path, body)
    assert (response.status_code, response.json()["code"]) == (502, code)
    assert response.json()["requestId"] == REQUEST_ID


def test_fetch_failure_is_reported_separately() -> None:
    response = post(make_client(lambda _: httpx2.Response(403)), "transcriptions", STT)
    assert (response.status_code, response.json()["code"]) == (502, "AUDIO_FETCH_FAILED")


def test_speech_synthesis() -> None:
    response = post(make_client(), "speech-syntheses", TTS)
    assert (response.status_code, response.content) == (200, b"MP3")
    assert response.headers["content-type"] == "audio/mpeg"
    assert response.headers["x-request-id"] == REQUEST_ID


@pytest.mark.parametrize("change", [{"voice": "en-US-JennyNeural"}, {"text": ""}, {"rate": "turbo"}])
def test_invalid_synthesis_request(change: dict[str, Any]) -> None:
    response = post(make_client(), "speech-syntheses", {**TTS, **change})
    assert (response.status_code, response.json()["code"]) == (400, "INVALID_INPUT")


def test_embeddings_follow_request_order() -> None:
    response = post(make_client(), "embeddings", EMBED)
    assert response.json() == {
        "requestId": REQUEST_ID,
        "model": "actual-embedding",
        "dimension": 2,
        "vectors": [[0.1, 0.2], [0.3, 0.4]],
    }


def test_embedding_limits() -> None:
    def echo(request: httpx2.Request) -> httpx2.Response:
        count = len(json.loads(request.content)["input"])
        return embedding_response([(index, [0.1]) for index in range(count)])

    client = make_client(echo)
    assert post(client, "embeddings", {**EMBED, "texts": ["가"] * 100}).status_code == 200
    for change in ({"texts": ["가"] * 101}, {"texts": []}, {"texts": [""]}, {"purpose": "X"}):
        assert post(client, "embeddings", {**EMBED, **change}).status_code == 400


@pytest.mark.parametrize("response", [httpx2.Response(429), httpx2.Response(500), embedding_response([(0, [0.1])])])
def test_embedding_failures(response: httpx2.Response) -> None:
    result = post(make_client(lambda _: response), "embeddings", EMBED)
    assert (result.status_code, result.json()["code"]) == (502, "EMBEDDING_FAILED")


UPLOAD = f"transcriptions/upload?requestId={REQUEST_ID}&locale=ko-KR"


def upload(client: TestClient, audio: bytes, content_type: str = "video/webm;codecs=vp8,opus", path: str = UPLOAD):
    headers = {"X-Internal-Token": INTERNAL_TOKEN, "Content-Type": content_type}
    return client.post(f"/internal/v1/{path}", content=audio, headers=headers)


def test_transcription_from_uploaded_audio(caplog: pytest.LogCaptureFixture) -> None:
    caplog.set_level(logging.DEBUG)
    response = upload(make_client(), b"AUDIO")
    assert response.status_code == 200
    assert response.json() == {
        "requestId": REQUEST_ID,
        "text": "답변 원문",
        "durationSec": 1.5,
        "phraseHintsApplied": False,
    }
    assert "답변 원문" not in caplog.text


def test_uploaded_audio_sends_phrase_hints() -> None:
    seen: list[str] = []

    def capture(request: httpx2.Request) -> httpx2.Response:
        seen.append(request.content.decode())
        return handle(request)

    response = upload(
        make_client(capture), b"AUDIO", path=f"{UPLOAD}&phraseHints=B%2BTree&phraseHints=%EC%B9%B4%EB%94%94"
    )
    assert response.json()["phraseHintsApplied"] is True
    assert 'name="prompt"\r\n\r\nB+Tree, 카디\r\n' in seen[0]


def test_uploaded_audio_limits() -> None:
    client = make_client()
    client.app.state.settings = client.app.state.settings.model_copy(update={"audio_max_bytes": 4})  # pyright: ignore[reportAttributeAccessIssue]
    too_large = upload(client, b"AUDIO")
    assert (too_large.status_code, too_large.json()["code"]) == (400, "INVALID_INPUT")
    assert too_large.json()["requestId"] == REQUEST_ID
    for response in (
        upload(make_client(), b"AUDIO", "text/html"),
        upload(make_client(), b""),
        upload(make_client(), b"AUDIO", path="transcriptions/upload?locale=ko-KR"),
        upload(make_client(), b"AUDIO", path=f"{UPLOAD}&phraseHints="),
        upload(make_client(), b"AUDIO", path=f"{UPLOAD}&phraseHints={'가' * 51}"),
        upload(make_client(), b"AUDIO", path=UPLOAD + "&phraseHints=a" * 101),
    ):
        assert (response.status_code, response.json()["code"]) == (400, "INVALID_INPUT")


def test_uploaded_audio_needs_internal_token() -> None:
    response = make_client().post(
        f"/internal/v1/{UPLOAD}", content=b"AUDIO", headers={"X-Internal-Token": "wrong", "Content-Type": "audio/webm"}
    )
    assert response.status_code == 401


def test_speech_without_keys_is_503() -> None:
    settings = make_settings().model_copy(
        update={"groq_api_key": SecretStr(""), "azure_speech_key": SecretStr(""), "azure_speech_region": ""}
    )
    client = TestClient(create_app(settings, PROVIDER_MODELS, EMBEDDING))
    for response in (
        client.post("/internal/v1/transcriptions", json=STT, headers={"X-Internal-Token": INTERNAL_TOKEN}),
        client.post("/internal/v1/speech-syntheses", json=TTS, headers={"X-Internal-Token": INTERNAL_TOKEN}),
        upload(client, b"AUDIO"),
    ):
        assert (response.status_code, response.json()["code"]) == (503, "SPEECH_NOT_CONFIGURED")


@pytest.mark.parametrize(
    ("path", "body"),
    [
        ("speech-syntheses", {**TTS, "text": "가" * 1001}),
        ("transcriptions", {**STT, "phraseHints": ["가" * 51]}),
        ("transcriptions", {**STT, "phraseHints": ["가"] * 101}),
        ("embeddings", {**EMBED, "texts": ["가" * 6001]}),
    ],
)
def test_input_limits_are_400(path: str, body: dict[str, Any]) -> None:
    assert post(make_client(), path, body).status_code == 400
