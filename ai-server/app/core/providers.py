"""LLM·임베딩 제공자 선택. 개발자는 이 파일만 고쳐 작업별 제공자와 모델을 바꾼다."""

from collections.abc import Mapping
from dataclasses import dataclass
from enum import StrEnum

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


@dataclass(frozen=True)
class ModelSpec:
    """temperature가 None이면 파라미터를 보내지 않는다."""

    provider: LLMProvider
    model: str
    temperature: float | None
    max_output_tokens: int
    timeout_s: float


@dataclass(frozen=True)
class EmbeddingSpec:
    provider: EmbeddingProvider
    model: str


MODEL_NOT_SET = "<SET_ME>"

# TODO: 모델 미정(기획서 5장). 팀이 정한 모델 ID를 넣는다. 남아 있으면 서버가 뜨지 않는다.
# TODO: TURN_CHECK·THREAD_EVALUATION 밖의 토큰·타임아웃은 계획서에 값이 없어 임시로 두었다. 실측 후 정한다.
# Anthropic은 temperature를 받지 않으므로 None으로 둔다.
TASK_MODELS: Mapping[LLMTask, ModelSpec] = {
    LLMTask.COMPETENCY_EXTRACTION: ModelSpec(LLMProvider.OPENAI, MODEL_NOT_SET, 0, 3000, 60),
    LLMTask.EXP_QUESTION_GENERATION: ModelSpec(LLMProvider.OPENAI, MODEL_NOT_SET, 0.3, 3000, 60),
    LLMTask.TURN_CHECK: ModelSpec(LLMProvider.OPENAI, MODEL_NOT_SET, 0, 800, 8),
    LLMTask.CS_TURN_EVALUATION: ModelSpec(LLMProvider.OPENAI, MODEL_NOT_SET, 0, 800, 8),
    LLMTask.THREAD_EVALUATION: ModelSpec(LLMProvider.ANTHROPIC, MODEL_NOT_SET, None, 3000, 60),
    LLMTask.CS_FEEDBACK: ModelSpec(LLMProvider.OPENAI, MODEL_NOT_SET, 0, 3000, 60),
    LLMTask.EXPERIENCE_FIT: ModelSpec(LLMProvider.OPENAI, MODEL_NOT_SET, 0, 3000, 60),
}
EMBEDDING = EmbeddingSpec(EmbeddingProvider.OPENAI, MODEL_NOT_SET)


def api_key(settings: Settings, provider: LLMProvider | EmbeddingProvider) -> SecretStr:
    keys = {"openai": settings.openai_api_key, "anthropic": settings.anthropic_api_key}
    return keys[provider.value]


def validate_providers(settings: Settings, task_models: Mapping[LLMTask, ModelSpec], embedding: EmbeddingSpec) -> None:
    """작업별 모델, 모델 ID, 쓰는 제공자의 키를 시작 시 확인한다."""
    problems = [f"{task}: ModelSpec 없음" for task in LLMTask if task not in task_models]
    models = {**{task.value: spec.model for task, spec in task_models.items()}, "embedding": embedding.model}
    problems += [f"{name}: 모델 ID 미설정" for name, model in models.items() if not model or model == MODEL_NOT_SET]
    problems += [
        f"{task}: Anthropic은 temperature를 받지 않는다(None으로 둔다)"
        for task, spec in task_models.items()
        if spec.provider is LLMProvider.ANTHROPIC and spec.temperature is not None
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
