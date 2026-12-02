"""인성 면접의 최종 판정."""

from collections.abc import Mapping, Sequence
from typing import Any

from app.domain.evidence import evidence_found
from app.domain.feedback import has_score_words, has_trait_words
from app.enums import AnswerBasis, InterviewType, ObservedLevel, QuestionKind
from app.prompts.base import RenderedPrompt
from app.prompts.personality import (
    THREAD_EVALUATION_PROMPT_ID,
    THREAD_EVALUATION_PROMPT_VERSION,
    thread_evaluation_prompt,
)
from app.rubrics.models import RubricBundle, Unit
from app.schemas.personality import PersonalityThreadRequest
from app.schemas.threads import Feedback, JudgedTurn, Thread
from app.services.personality.probe_policy import SITUATIONAL_PROBE
from app.services.thread_evaluator import ThreadEvaluator

_NO_VALUES_NOTE = "공고에 핵심가치가 없어 가치 정합은 확인하지 않았습니다."
_HYPOTHETICAL_NOTE = "가정형으로 답한 부분은 실제 경험보다 낮게 반영됩니다."


class PersonalityThreadEvaluator(ThreadEvaluator[PersonalityThreadRequest]):
    interview_type = InterviewType.PERSONALITY
    prompt_id = THREAD_EVALUATION_PROMPT_ID
    prompt_version = THREAD_EVALUATION_PROMPT_VERSION

    def build_prompt(
        self,
        request: PersonalityThreadRequest,
        bundle: RubricBundle,
        units: Sequence[Unit],
        conversation: Sequence[tuple[QuestionKind, str, str]],
        is_retry: bool,
    ) -> RenderedPrompt:
        return thread_evaluation_prompt(bundle, units, conversation, request.core_values, is_retry=is_retry)

    def adjust_basis(
        self, items: Sequence[dict[str, Any]], turns: Sequence[JudgedTurn], answers: Sequence[str]
    ) -> None:
        """근거가 가정형 질문의 답변에만 있으면 LLM 값과 관계없이 HYPOTHETICAL이다."""
        pairs = list(zip(turns, answers, strict=True))
        situational = [answer for turn, answer in pairs if turn.probe_id == SITUATIONAL_PROBE]
        actual = [answer for turn, answer in pairs if turn.probe_id != SITUATIONAL_PROBE]
        for item in items:
            evidence = item["evidence"]
            if evidence_found(evidence, situational) and not evidence_found(evidence, actual):
                item["basis"] = AnswerBasis.HYPOTHETICAL

    def is_bad_text(self, text: str) -> bool:
        return has_score_words(text) or has_trait_words(text)

    def add_notes(
        self, feedback: Feedback, items: Sequence[Mapping[str, Any]], request: PersonalityThreadRequest
    ) -> Feedback:
        notes = [] if request.core_values else [_NO_VALUES_NOTE]
        if any(
            item["basis"] == AnswerBasis.HYPOTHETICAL and item["observed"] != ObservedLevel.NOT_OBSERVED
            for item in items
        ):
            notes.append(_HYPOTHETICAL_NOTE)
        return feedback.model_copy(update={"not_verified": [*feedback.not_verified, *notes]})

    def evasive_goal(self, thread: Thread, units: Sequence[Unit]) -> str:
        """질문 의도가 능력단위 정의 문장이라 단위 이름을 쓴다."""
        return ", ".join(unit.unit for unit in units)
