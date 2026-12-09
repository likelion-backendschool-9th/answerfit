"""PT 면접의 최종 판정. 발표(메인 답변)와 질의응답(꼬리질문 답변)을 한 번에 본다."""

from collections.abc import Mapping, Sequence
from typing import Any

from app.enums import AnswerBasis, CompanyType, InterviewType, QuestionKind
from app.prompts.base import RenderedPrompt
from app.prompts.pt import (
    DELIVERY_KEYS,
    THREAD_EVALUATION_PROMPT_ID,
    THREAD_EVALUATION_PROMPT_VERSION,
    thread_evaluation_prompt,
)
from app.rubrics.models import RubricBundle, Unit
from app.schemas.pt import PtThreadRequest
from app.schemas.threads import Feedback, JudgedTurn, Thread
from app.services.thread_evaluator import ThreadEvaluator

# _article_policy: 요약만 보냈으면 기사 이해 판정이 요약 기준임을 밝힌다.
SUMMARY_ONLY_NOTE = "기사 원문이 아닌 제목과 요약을 기준으로 기사 이해를 판정했습니다."


class PtThreadEvaluator(ThreadEvaluator[PtThreadRequest]):
    interview_type = InterviewType.PT

    def rubric(self, request: PtThreadRequest) -> RubricBundle:
        """공기업도 기사 견해 발표라 사기업 PT 기준(pt.json)으로 판정한다.

        NCS 과제로 만든 예전 공기업 회차(taskId 있음)는 PublicPtThreadEvaluator가 맡는다.
        """
        return self._rubrics.get(InterviewType.PT, CompanyType.PRIVATE)

    prompt_id = THREAD_EVALUATION_PROMPT_ID
    prompt_version = THREAD_EVALUATION_PROMPT_VERSION
    delivery_keys = DELIVERY_KEYS

    def build_prompt(
        self,
        request: PtThreadRequest,
        bundle: RubricBundle,
        units: Sequence[Unit],
        conversation: Sequence[tuple[QuestionKind, str, str]],
        is_retry: bool,
    ) -> RenderedPrompt:
        return thread_evaluation_prompt(bundle, units, conversation, request.article, request.memo, is_retry=is_retry)

    def adjust_basis(
        self, items: Sequence[dict[str, Any]], turns: Sequence[JudgedTurn], answers: Sequence[str]
    ) -> None:
        """PT는 제안 자체를 보므로 가정형 상한을 두지 않는다."""
        for item in items:
            item["basis"] = AnswerBasis.ACTUAL

    def criteria_sources(self, answers: Sequence[str], request: PtThreadRequest) -> Sequence[str]:
        """메모도 준거 근거가 된다. 발표 전달력은 말한 것만 본다.
        shortcut: 메모 근거를 U4에도 허용한다. U4 판정이 메모를 인용하면 그때 단위별로 나눈다."""
        return [*answers, request.memo]

    def add_notes(self, feedback: Feedback, items: Sequence[Mapping[str, Any]], request: PtThreadRequest) -> Feedback:
        return feedback.model_copy(update={"not_verified": [*feedback.not_verified, SUMMARY_ONLY_NOTE]})

    def evasive_goal(self, thread: Thread, units: Sequence[Unit]) -> str:
        """메인 질문 의도는 코드 값이라 쓰지 않는다."""
        return "AI·IT 이슈에 대한 견해 발표"
