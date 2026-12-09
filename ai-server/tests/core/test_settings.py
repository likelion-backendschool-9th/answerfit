import pytest

from app.core.settings import Settings


def test_empty_values_fall_back_to_defaults(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setenv("INTERNAL_TOKEN", "token")
    monkeypatch.setenv("LLM_MAX_CONCURRENCY", "4")
    monkeypatch.setenv("EMBEDDING_TIMEOUT_S", "8")
    monkeypatch.setenv("GROQ_STT_MODEL", "")
    monkeypatch.setenv("TTS_VOICES", "")

    settings = Settings(_env_file=None)  # pyright: ignore[reportCallIssue]

    assert settings.groq_stt_model == "whisper-large-v3"
    assert settings.tts_voice_names == {"ko-KR-SunHiNeural", "ko-KR-InJoonNeural"}
