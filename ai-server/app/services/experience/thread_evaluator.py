"""경험 면접의 최종 판정."""

from collections.abc import Sequence
from typing import Any

from app.enums import InterviewType, ObservedLevel, QuestionKind
from app.prompts.base import RenderedPrompt
from app.prompts.experience import (
    THREAD_EVALUATION_PROMPT_ID,
    THREAD_EVALUATION_PROMPT_VERSION,
    thread_evaluation_prompt,
)
from app.rubrics.models import RubricBundle, Unit
from app.schemas.experience import ExperienceThreadRequest
from app.services.experience.question_validator import JD_CRITERION
from app.services.thread_evaluator import ThreadEvaluator


class ExperienceThreadEvaluator(ThreadEvaluator[ExperienceThreadRequest]):
    interview_type = InterviewType.EXPERIENCE
    prompt_id = THREAD_EVALUATION_PROMPT_ID
    prompt_version = THREAD_EVALUATION_PROMPT_VERSION

    def build_prompt(
        self,
        request: ExperienceThreadRequest,
        bundle: RubricBundle,
        units: Sequence[Unit],
        conversation: Sequence[tuple[QuestionKind, str, str]],
        is_retry: bool,
    ) -> RenderedPrompt:
        return thread_evaluation_prompt(bundle, units, conversation, is_retry=is_retry)

    def force_levels(self, items: Sequence[dict[str, Any]], request: ExperienceThreadRequest) -> None:
        for item in items:
            if item["id"] == JD_CRITERION and not request.has_job_description:
                item["observed"] = ObservedLevel.NOT_OBSERVED
