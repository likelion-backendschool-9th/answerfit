from dataclasses import replace

import pytest
from fastapi.testclient import TestClient

from app.core.errors import AppError, ErrorCode
from app.core.providers import PROVIDER_MODELS as REAL_PROVIDER_MODELS
from app.core.providers import LLMProvider, LLMTask, ModelSpec
from app.core.settings import load_settings
from app.main import create_app
from tests.fakes import EMBEDDING, INTERNAL_TOKEN, TASK_MODELS, make_settings

REQUEST_ID = "0b0f7f0e-6a3c-4f5e-9d0e-0c8a0f5b1a11"

ANTHROPIC = ModelSpec(LLMProvider.ANTHROPIC, "fake-claude", "low", 800, 8)
CLAUDE_MODELS = {task: ANTHROPIC for task in LLMTask}
BOTH = {LLMProvider.OPENAI: TASK_MODELS, LLMProvider.ANTHROPIC: CLAUDE_MODELS}


def test_real_models_pass_validation() -> None:
    assert set(REAL_PROVIDER_MODELS) == set(LLMProvider)
    assert all(set(models) == set(LLMTask) for models in REAL_PROVIDER_MODELS.values())
    create_app(make_settings())


@pytest.mark.parametrize(
    ("settings", "provider_models", "embedding", "expected"),
    [
        (
            make_settings(),
            {
                LLMProvider.OPENAI: {
                    **TASK_MODELS,
                    LLMTask.TURN_CHECK: replace(TASK_MODELS[LLMTask.TURN_CHECK], model="<SET_ME>"),
                }
            },
            EMBEDDING,
            "turn_check: 모델 ID",
        ),
        (make_settings(), BOTH, replace(EMBEDDING, model="<SET_ME>"), "embedding: 모델 ID"),
        (
            make_settings(),
            {LLMProvider.OPENAI: {LLMTask.TURN_CHECK: TASK_MODELS[LLMTask.TURN_CHECK]}},
            EMBEDDING,
            "ModelSpec 없음",
        ),
        # Claude 키만 있어도 임베딩은 OpenAI 키가 필요하다.
        (make_settings(openai_api_key=""), BOTH, EMBEDDING, "OPENAI_API_KEY 없음(임베딩)"),
        (make_settings(anthropic_api_key=""), {LLMProvider.ANTHROPIC: CLAUDE_MODELS}, EMBEDDING, "LLM API 키 없음"),
        (
            make_settings(),
            {LLMProvider.ANTHROPIC: {**CLAUDE_MODELS, LLMTask.TURN_CHECK: TASK_MODELS[LLMTask.TURN_CHECK]}},
            EMBEDDING,
            "다른 제공자",
        ),
        (
            make_settings(),
            {LLMProvider.ANTHROPIC: {**CLAUDE_MODELS, LLMTask.THREAD_EVALUATION: replace(ANTHROPIC, effort="none")}},
            EMBEDDING,
            "effort",
        ),
    ],
)
def test_invalid_config_stops_startup(settings, provider_models, embedding, expected) -> None:
    with pytest.raises(AppError) as caught:
        create_app(settings, provider_models, embedding)
    assert caught.value.code is ErrorCode.CONFIG_INVALID
    assert expected in caught.value.message


def test_starts_with_provider_that_has_key() -> None:
    # LLM_PROVIDER 기본값은 anthropic이지만 키가 없으면 키가 있는 GPT로 시작한다.
    app = create_app(make_settings(anthropic_api_key=""), BOTH, EMBEDDING)
    assert app.state.llm_provider is LLMProvider.OPENAI
    assert create_app(make_settings(), BOTH, EMBEDDING).state.llm_provider is LLMProvider.ANTHROPIC


def test_llm_status_switches_only_to_provider_with_key() -> None:
    app = create_app(make_settings(anthropic_api_key=""), BOTH, EMBEDDING)
    client = TestClient(app, headers={"X-Internal-Token": INTERNAL_TOKEN})

    def status(active: str | None) -> dict:
        response = client.post("/internal/v1/llm-status", json={"requestId": REQUEST_ID, "activeProvider": active})
        assert response.status_code == 200
        return response.json()

    # 키가 없는 Claude는 고를 수 없어 GPT로 남는다.
    body = status("anthropic")
    assert body["activeProvider"] == "openai"
    keys = {item["provider"]: (item["keyConfigured"], item["models"]) for item in body["providers"]}
    assert keys == {"openai": (True, ["fake-model"]), "anthropic": (False, ["fake-claude"])}

    both = create_app(make_settings(), BOTH, EMBEDDING)
    client = TestClient(both, headers={"X-Internal-Token": INTERNAL_TOKEN})
    assert status("openai")["activeProvider"] == "openai"
    assert both.state.llm_runner.statuses()[0].models == ["fake-model"]
    assert status(None)["activeProvider"] == "openai"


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


def test_older_provider_selection_cannot_override_newer_one() -> None:
    app = create_app(make_settings(), BOTH, EMBEDDING)
    client = TestClient(app, headers={"X-Internal-Token": INTERNAL_TOKEN})
    for provider, version, expected in [
        ("openai", 5, "openai"),
        ("anthropic", 4, "openai"),
        ("anthropic", 6, "anthropic"),
    ]:
        body = client.post(
            "/internal/v1/llm-status",
            json={"requestId": REQUEST_ID, "activeProvider": provider, "providerVersion": version},
        ).json()
        assert body["activeProvider"] == expected
