from collections.abc import AsyncGenerator
from typing import Any

import aiohttp
import pytest
from edge_tts.exceptions import NoAudioReceived

from app.clients import edge_speech
from app.clients.edge_speech import EdgeSpeechClient
from app.core.errors import AppError, ErrorCode


def fake_communicate(chunks: list[dict[str, Any]] | Exception, calls: list[dict[str, Any]]) -> type:
    class FakeCommunicate:
        def __init__(self, text: str, voice: str, *, rate: str) -> None:
            calls.append({"text": text, "voice": voice, "rate": rate})

        async def stream(self) -> AsyncGenerator[dict[str, Any], None]:
            if isinstance(chunks, Exception):
                raise chunks
            for chunk in chunks:
                yield chunk

    return FakeCommunicate


async def test_joins_audio_chunks_and_passes_voice_and_rate(monkeypatch: pytest.MonkeyPatch) -> None:
    calls: list[dict[str, Any]] = []
    chunks = [{"type": "audio", "data": b"MP"}, {"type": "SentenceBoundary"}, {"type": "audio", "data": b"3"}]
    monkeypatch.setattr(edge_speech.edge_tts, "Communicate", fake_communicate(chunks, calls))

    assert await EdgeSpeechClient().synthesize("질문 <1>", "ko-KR-SunHiNeural", "+15%") == b"MP3"
    assert await EdgeSpeechClient().synthesize("질문", "ko-KR-InJoonNeural") == b"MP3"
    assert calls == [
        {"text": "질문 <1>", "voice": "ko-KR-SunHiNeural", "rate": "+15%"},
        {"text": "질문", "voice": "ko-KR-InJoonNeural", "rate": "+0%"},
    ]


@pytest.mark.parametrize(
    "outcome", [[], [{"type": "WordBoundary"}], NoAudioReceived("x"), aiohttp.ClientConnectionError("x"), ValueError()]
)
async def test_failures_are_tts_failed(
    outcome: list[dict[str, Any]] | Exception, monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setattr(edge_speech.edge_tts, "Communicate", fake_communicate(outcome, []))
    with pytest.raises(AppError) as caught:
        await EdgeSpeechClient().synthesize("질문", "ko-KR-SunHiNeural")
    assert caught.value.code is ErrorCode.TTS_FAILED
