"""LLM·임베딩 제공자 선택. 개발자는 이 파일만 고쳐 작업별 제공자와 모델을 바꾼다."""

from collections.abc import Mapping
from dataclasses import dataclass
from enum import StrEnum
from typing import Literal

from pydantic import SecretStr

from app.core.errors import AppError, ErrorCode
from app.core.settings import Settings


class LLMProvider(StrEnum):
    OPENAI = "openai"
    ANTHROPIC = "anthropic"


class EmbeddingProvider(StrEnum):
    """Anthropic은 자체 임베딩 API가 없어 LLM과 따로 둔다."""

    OPENAI = "openai"


class LLMTask(StrEnum):
    COMPETENCY_EXTRACTION = "competency_extraction"
    EXP_QUESTION_GENERATION = "exp_question_generation"
    TURN_CHECK = "turn_check"
    CS_TURN_EVALUATION = "cs_turn_evaluation"
    THREAD_EVALUATION = "thread_evaluation"
    CS_FEEDBACK = "cs_feedback"
    EXPERIENCE_FIT = "experience_fit"
    QUESTION_ANSWER = "question_answer"
    PT_QUESTION_GENERATION = "pt_question_generation"


Effort = Literal["none", "low", "medium", "high"]


@dataclass(frozen=True)
class ModelSpec:
    """effort는 생각의 깊이다. 생각도 max_output_tokens와 timeout_s를 함께 쓴다.

    두 제공자의 지금 모델은 temperature를 받지 않아 두지 않는다. none은 OpenAI만 받는다.
    """

    provider: LLMProvider
    model: str
    effort: Effort
    max_output_tokens: int
    timeout_s: float


@dataclass(frozen=True)
class EmbeddingSpec:
    provider: EmbeddingProvider
    model: str


MODEL_NOT_SET = "<SET_ME>"

_GPT = "gpt-6-sol"
_SONNET = "claude-sonnet-5-5"
_HAIKU = "claude-haiku-5-5"

# 관리자가 AI 토큰 관리 화면에서 고른 제공자의 묶음을 모든 작업에 쓴다. 시작할 때는 LLM_PROVIDER를 쓴다.
# Claude는 점수와 질문을 정하는 분석에 Sonnet, 추출·진행 점검·문장 쓰기에 Haiku를 쓴다.
# TODO: 토큰·타임아웃은 실측 전 값이다. 특히 CS 턴 판정이 8초 안에 끝나는지 먼저 잰다.
PROVIDER_MODELS: Mapping[LLMProvider, Mapping[LLMTask, ModelSpec]] = {
    LLMProvider.ANTHROPIC: {
        LLMTask.COMPETENCY_EXTRACTION: ModelSpec(LLMProvider.ANTHROPIC, _HAIKU, "low", 5000, 60),
        LLMTask.EXP_QUESTION_GENERATION: ModelSpec(LLMProvider.ANTHROPIC, _SONNET, "low", 10000, 45),
        LLMTask.TURN_CHECK: ModelSpec(LLMProvider.ANTHROPIC, _HAIKU, "low", 3000, 8),
        LLMTask.CS_TURN_EVALUATION: ModelSpec(LLMProvider.ANTHROPIC, _HAIKU, "low", 2500, 8),
        LLMTask.THREAD_EVALUATION: ModelSpec(LLMProvider.ANTHROPIC, _SONNET, "medium", 12000, 80),
        LLMTask.CS_FEEDBACK: ModelSpec(LLMProvider.ANTHROPIC, _HAIKU, "medium", 5000, 45),
        LLMTask.EXPERIENCE_FIT: ModelSpec(LLMProvider.ANTHROPIC, _SONNET, "medium", 6000, 60),
        LLMTask.QUESTION_ANSWER: ModelSpec(LLMProvider.ANTHROPIC, _SONNET, "low", 5000, 27),
        LLMTask.PT_QUESTION_GENERATION: ModelSpec(LLMProvider.ANTHROPIC, _SONNET, "low", 6000, 45),
    },
    LLMProvider.OPENAI: {
        LLMTask.COMPETENCY_EXTRACTION: ModelSpec(LLMProvider.OPENAI, _GPT, "low", 5000, 60),
        LLMTask.EXP_QUESTION_GENERATION: ModelSpec(LLMProvider.OPENAI, _GPT, "low", 10000, 45),
        LLMTask.TURN_CHECK: ModelSpec(LLMProvider.OPENAI, _GPT, "none", 3000, 8),
        LLMTask.CS_TURN_EVALUATION: ModelSpec(LLMProvider.OPENAI, _GPT, "none", 2500, 8),
        LLMTask.THREAD_EVALUATION: ModelSpec(LLMProvider.OPENAI, _GPT, "medium", 12000, 80),
        LLMTask.CS_FEEDBACK: ModelSpec(LLMProvider.OPENAI, _GPT, "medium", 5000, 45),
        LLMTask.EXPERIENCE_FIT: ModelSpec(LLMProvider.OPENAI, _GPT, "medium", 6000, 60),
        LLMTask.QUESTION_ANSWER: ModelSpec(LLMProvider.OPENAI, _GPT, "low", 5000, 27),
        LLMTask.PT_QUESTION_GENERATION: ModelSpec(LLMProvider.OPENAI, _GPT, "low", 6000, 45),
    },
}
EMBEDDING = EmbeddingSpec(EmbeddingProvider.OPENAI, "text-embedding-3-small")


def api_key(settings: Settings, provider: LLMProvider | EmbeddingProvider) -> SecretStr:
    keys = {"openai": settings.openai_api_key, "anthropic": settings.anthropic_api_key}
    return keys[provider.value]


def has_key(settings: Settings, provider: LLMProvider) -> bool:
    return bool(api_key(settings, provider).get_secret_value())


def start_provider(settings: Settings, provider_models: Mapping[LLMProvider, object]) -> LLMProvider:
    """LLM_PROVIDER에 키가 있으면 그것, 없으면 키가 있는 첫 제공자. validate_providers 뒤에 부른다."""
    wanted = LLMProvider(settings.llm_provider)
    if wanted in provider_models and has_key(settings, wanted):
        return wanted
    return next(provider for provider in provider_models if has_key(settings, provider))


def validate_providers(
    settings: Settings,
    provider_models: Mapping[LLMProvider, Mapping[LLMTask, ModelSpec]],
    embedding: EmbeddingSpec,
) -> None:
    """제공자 묶음마다 작업별 모델과 모델 ID를, 키는 임베딩 것과 LLM 제공자 하나 이상을 시작 시 확인한다."""
    problems: list[str] = []
    for provider, task_models in provider_models.items():
        problems += [f"{provider}/{task}: ModelSpec 없음" for task in LLMTask if task not in task_models]
        problems += [
            f"{provider}/{task}: 모델 ID 미설정"
            for task, spec in task_models.items()
            if not spec.model or spec.model == MODEL_NOT_SET
        ]
        problems += [
            f"{provider}/{task}: 다른 제공자의 모델이다"
            for task, spec in task_models.items()
            if spec.provider is not provider
        ]
        problems += [
            f"{provider}/{task}: Anthropic은 effort none을 받지 않는다"
            for task, spec in task_models.items()
            if spec.provider is LLMProvider.ANTHROPIC and spec.effort == "none"
        ]
    if not embedding.model or embedding.model == MODEL_NOT_SET:
        problems.append("embedding: 모델 ID 미설정")
    if not api_key(settings, embedding.provider).get_secret_value():
        problems.append(f"{embedding.provider.value.upper()}_API_KEY 없음(임베딩)")
    if not any(has_key(settings, provider) for provider in provider_models):
        problems.append("LLM API 키 없음: " + ", ".join(f"{p.value.upper()}_API_KEY" for p in provider_models))
    if problems:
        raise AppError(ErrorCode.CONFIG_INVALID, "; ".join(problems))
