from dataclasses import replace

import pytest

from app.core.errors import AppError, ErrorCode
from app.core.providers import TASK_MODELS as REAL_TASK_MODELS
from app.core.providers import LLMProvider, LLMTask, ModelSpec
from app.core.settings import load_settings
from app.main import create_app
from tests.fakes import EMBEDDING, TASK_MODELS, make_settings

ANTHROPIC = ModelSpec(LLMProvider.ANTHROPIC, "fake-model", "low", 800, 8)


def test_real_models_pass_validation() -> None:
    assert set(REAL_TASK_MODELS) == set(LLMTask)
    create_app(make_settings())


@pytest.mark.parametrize(
    ("settings", "task_models", "embedding", "expected"),
    [
        (
            make_settings(),
            {**TASK_MODELS, LLMTask.TURN_CHECK: replace(TASK_MODELS[LLMTask.TURN_CHECK], model="<SET_ME>")},
            EMBEDDING,
            "turn_check: 모델 ID",
        ),
        (make_settings(), TASK_MODELS, replace(EMBEDDING, model="<SET_ME>"), "embedding: 모델 ID"),
        (make_settings(), {LLMTask.TURN_CHECK: TASK_MODELS[LLMTask.TURN_CHECK]}, EMBEDDING, "ModelSpec 없음"),
        (make_settings(openai_api_key=""), TASK_MODELS, EMBEDDING, "OPENAI_API_KEY"),
        # LLM을 모두 Anthropic으로 두어도 임베딩은 OpenAI 키가 필요하다.
        (make_settings(openai_api_key=""), {task: ANTHROPIC for task in LLMTask}, EMBEDDING, "OPENAI_API_KEY"),
        (
            make_settings(anthropic_api_key=""),
            {**TASK_MODELS, LLMTask.THREAD_EVALUATION: ANTHROPIC},
            EMBEDDING,
            "ANTHROPIC_API_KEY",
        ),
        (
            make_settings(),
            {**TASK_MODELS, LLMTask.THREAD_EVALUATION: replace(ANTHROPIC, effort="none")},
            EMBEDDING,
            "effort",
        ),
    ],
)
def test_invalid_config_stops_startup(settings, task_models, embedding, expected) -> None:
    with pytest.raises(AppError) as caught:
        create_app(settings, task_models, embedding)
    assert caught.value.code is ErrorCode.CONFIG_INVALID
    assert expected in caught.value.message


def test_unused_provider_needs_no_key() -> None:
    create_app(make_settings(anthropic_api_key=""), TASK_MODELS, EMBEDDING)


def test_missing_settings_stop_startup_without_leaking_keys(monkeypatch, tmp_path) -> None:
    monkeypatch.chdir(tmp_path)
    monkeypatch.delenv("INTERNAL_TOKEN", raising=False)
    monkeypatch.setenv("LLM_MAX_CONCURRENCY", "0")
    monkeypatch.setenv("OPENAI_API_KEY", "sk-secret-value")
    with pytest.raises(AppError) as caught:
        load_settings()
    assert caught.value.code is ErrorCode.CONFIG_INVALID
    assert "INTERNAL_TOKEN" in caught.value.message and "LLM_MAX_CONCURRENCY" in caught.value.message
    assert "sk-secret-value" not in f"{caught.value}{caught.value.__cause__}"
