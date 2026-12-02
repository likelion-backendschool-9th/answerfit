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

# 점수와 질문을 정하는 분석은 고가형(GPT-6 Sol, Sonnet), 추출·진행 점검·문장 쓰기는 저가형(Haiku)이 맡는다.
# TODO: 토큰·타임아웃은 실측 전 값이다. 특히 CS 턴 판정이 8초 안에 끝나는지 먼저 잰다.
TASK_MODELS: Mapping[LLMTask, ModelSpec] = {
    LLMTask.COMPETENCY_EXTRACTION: ModelSpec(LLMProvider.ANTHROPIC, _HAIKU, "low", 5000, 60),
    LLMTask.EXP_QUESTION_GENERATION: ModelSpec(LLMProvider.ANTHROPIC, _SONNET, "low", 10000, 45),
    LLMTask.TURN_CHECK: ModelSpec(LLMProvider.ANTHROPIC, _HAIKU, "low", 3000, 8),
    LLMTask.CS_TURN_EVALUATION: ModelSpec(LLMProvider.OPENAI, _GPT, "none", 2500, 8),
    LLMTask.THREAD_EVALUATION: ModelSpec(LLMProvider.ANTHROPIC, _SONNET, "medium", 12000, 80),
    LLMTask.CS_FEEDBACK: ModelSpec(LLMProvider.ANTHROPIC, _HAIKU, "medium", 5000, 45),
    LLMTask.EXPERIENCE_FIT: ModelSpec(LLMProvider.ANTHROPIC, _SONNET, "medium", 6000, 60),
    LLMTask.QUESTION_ANSWER: ModelSpec(LLMProvider.OPENAI, _GPT, "low", 5000, 27),
}
EMBEDDING = EmbeddingSpec(EmbeddingProvider.OPENAI, "text-embedding-3-small")


def api_key(settings: Settings, provider: LLMProvider | EmbeddingProvider) -> SecretStr:
    keys = {"openai": settings.openai_api_key, "anthropic": settings.anthropic_api_key}
    return keys[provider.value]


def validate_providers(settings: Settings, task_models: Mapping[LLMTask, ModelSpec], embedding: EmbeddingSpec) -> None:
    """작업별 모델, 모델 ID, 쓰는 제공자의 키를 시작 시 확인한다."""
    problems = [f"{task}: ModelSpec 없음" for task in LLMTask if task not in task_models]
    models = {**{task.value: spec.model for task, spec in task_models.items()}, "embedding": embedding.model}
    problems += [f"{name}: 모델 ID 미설정" for name, model in models.items() if not model or model == MODEL_NOT_SET]
    problems += [
        f"{task}: Anthropic은 effort none을 받지 않는다"
        for task, spec in task_models.items()
        if spec.provider is LLMProvider.ANTHROPIC and spec.effort == "none"
    ]
    providers: dict[str, LLMProvider | EmbeddingProvider] = {s.provider.value: s.provider for s in task_models.values()}
    providers[embedding.provider.value] = embedding.provider
    problems += [
        f"{name.upper()}_API_KEY 없음"
        for name, provider in providers.items()
        if not api_key(settings, provider).get_secret_value()
    ]
    if problems:
        raise AppError(ErrorCode.CONFIG_INVALID, "; ".join(problems))
