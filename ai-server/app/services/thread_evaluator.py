"""메인 질문 하나의 대화를 최종 판정하는 공통 흐름. 경험과 인성 면접이 이어받아 다른 점만 정한다."""

import asyncio
import logging
from abc import ABC, abstractmethod
from collections.abc import Mapping, Sequence
from fractions import Fraction
from typing import Any, ClassVar

from app.core.errors import AppError, ErrorCode
from app.core.providers import LLMTask
from app.domain.evidence import apply_evidence_check
from app.domain.feedback import has_score_words
from app.domain.schema_builder import object_to_items
from app.domain.scoring import ScoreConfig, apply_situational_cap, question_score
from app.domain.text import josa, normalize_terms, unescape_data
from app.enums import InterviewType, ObservedLevel, PrecheckResult, QuestionKind
from app.prompts.base import RenderedPrompt
from app.prompts.blocks import DELIVERY_KEYS, shuffle_seed, shuffled_unit
from app.prompts.threads import thread_evaluation_schema
from app.rubrics.models import RubricBundle, Unit
from app.rubrics.registry import RubricRegistry
from app.schemas.base import LlmMeta
from app.schemas.judgment import DeliveryJudgment
from app.schemas.scoring import ZeroReason
from app.schemas.threads import (
    CriterionJudgment,
    Feedback,
    JudgedTurn,
    Thread,
    ThreadEvaluationRequest,
    ThreadEvaluationResponse,
)
from app.services.feedback import bad_fields, clean_feedback, parse_feedback
from app.services.judgment import judge_delivery, require_single_thread
from app.services.llm_runner import LLMRunner, total_meta
from app.services.scoring_service import score_status, thread_scores

logger = logging.getLogger(__name__)

EMPTY_FEEDBACK = Feedback(
    summary="",
    strengths=[],
    improvements=[],
    question_intent="",
    better_answer_direction="",
    study_keywords=[],
    not_verified=[],
)


class ThreadEvaluator[R: ThreadEvaluationRequest](ABC):
    interview_type: ClassVar[InterviewType]
    prompt_id: ClassVar[str]
    prompt_version: ClassVar[str]
    # {기본 역량 하위능력 이름: 스키마 키}. PT는 발표 전달력의 하위능력을 쓴다.
    delivery_keys: ClassVar[Mapping[str, str]] = DELIVERY_KEYS

    def __init__(self, runner: LLMRunner, rubrics: RubricRegistry, timeout_s: float) -> None:
        self._runner = runner
        self._rubrics = rubrics
        self._timeout_s = timeout_s

    @abstractmethod
    def build_prompt(
        self,
        request: R,
        bundle: RubricBundle,
        units: Sequence[Unit],
        conversation: Sequence[tuple[QuestionKind, str, str]],
        is_retry: bool,
    ) -> RenderedPrompt: ...

    def adjust_basis(
        self, items: Sequence[dict[str, Any]], turns: Sequence[JudgedTurn], answers: Sequence[str]
    ) -> None:
        """가정형 상한을 적용하기 전에 basis를 고친다."""
        return None

    def force_levels(self, items: Sequence[dict[str, Any]], request: R) -> None:
        """마지막에 코드가 정하는 관찰 수준."""
        return None

    def is_bad_text(self, text: str) -> bool:
        """피드백에 쓰면 안 되는 문장."""
        return has_score_words(text)

    def add_notes(self, feedback: Feedback, items: Sequence[Mapping[str, Any]], request: R) -> Feedback:
        """코드가 덧붙이는 안내."""
        return feedback

    def criteria_sources(self, answers: Sequence[str], request: R) -> Sequence[str]:
        """준거 근거를 찾을 글. PT는 메모도 넣는다."""
        return answers

    def evasive_goal(self, thread: Thread, units: Sequence[Unit]) -> str:
        return thread.intent.strip().rstrip(".") or "본인의 경험"

    async def evaluate(self, request: R) -> ThreadEvaluationResponse:
        try:
            async with asyncio.timeout(self._timeout_s):
                return await self._evaluate(request)
        except TimeoutError as exc:
            logger.warning("thread_timeout requestId=%s interviewType=%s", request.request_id, self.interview_type)
            raise AppError(ErrorCode.LLM_TIMEOUT, "최종 판정 시간이 초과되었다") from exc

    def rubric(self, request: R) -> RubricBundle:
        """판정에 쓸 평가 기준. 기본은 면접 유형과 기업 구분으로 고른다."""
        return self._rubrics.get(self.interview_type, request.company_type)

    async def _evaluate(self, request: R) -> ThreadEvaluationResponse:
        bundle = self.rubric(request)
        thread = request.thread
        require_single_thread(thread.main_question_id, thread.turns)
        units = _target_units(thread, bundle)
        main = thread.turns[0].precheck
        if main is PrecheckResult.EVASIVE:
            feedback = evasive_feedback(self.evasive_goal(thread, units), thread.intent)
            return self._respond(request, bundle, units, zero_reason="EVASIVE", feedback=feedback)
        if main is PrecheckResult.STT_NOISE:
            return self._respond(request, bundle, units, feedback=unscored("답변 음성을 알아듣지 못해"))
        has_valid_turn = any(turn.precheck is PrecheckResult.VALID for turn in thread.turns)
        # 질문이 지원자의 경험과 맞지 않았을 수 있어 0점 대신 평가에서 뺀다 (99 8장).
        if main is PrecheckResult.NO_EXPERIENCE and not has_valid_turn:
            return self._respond(request, bundle, units, feedback=unscored("관련 경험이 없다고 답해"))

        turns = [turn for turn in thread.turns if turn.precheck is not PrecheckResult.STT_NOISE]
        answers = [normalize_terms(turn.answer_text, bundle.stt_glossary) for turn in turns]
        conversation = [(turn.kind, turn.text, answer) for turn, answer in zip(turns, answers, strict=True)]
        seed = shuffle_seed(thread.main_question_id, self.prompt_version)
        shuffled = [shuffled_unit(unit, seed) for unit in units]
        schema = thread_evaluation_schema(self.prompt_id, shuffled, self.delivery_keys)

        metas: list[LlmMeta] = []
        data: dict[str, Any] = {}
        feedback = EMPTY_FEEDBACK
        # 피드백에 쓰면 안 되는 표현이 있으면 판정과 피드백이 어긋나지 않도록 전체를 한 번 다시 받는다.
        while not metas or (len(metas) == 1 and bad_fields(feedback, self.is_bad_text)):
            prompt = self.build_prompt(request, bundle, shuffled, conversation, bool(metas))
            run = await self._runner.run(LLMTask.THREAD_EVALUATION, prompt, schema, request_id=str(request.request_id))
            metas.append(run.meta)
            data = run.data
            feedback = parse_feedback(Feedback, data["feedback"])
        feedback, warnings = clean_feedback(feedback, self.is_bad_text)

        items = self._judge_criteria(data["criteria"], units, turns, answers, request, bundle.scoring)
        return self._respond(
            request,
            bundle,
            units,
            items=items,
            delivery=judge_delivery(data["delivery"], answers, bundle.scoring, self.delivery_keys),
            zero_reason="OFF_TOPIC" if data["off_topic"] else None,
            feedback=self.add_notes(feedback, items, request),
            blind_violations=[unescape_data(item) for item in data["blind_violations"]],
            warnings=warnings,
            meta=total_meta(metas),
        )

    def _judge_criteria(
        self,
        judged: Mapping[str, Mapping[str, Any]],
        units: Sequence[Unit],
        turns: Sequence[JudgedTurn],
        answers: Sequence[str],
        request: R,
        cfg: ScoreConfig,
    ) -> list[dict[str, Any]]:
        """LLM 판정에 근거 검증, 가정형 상한, 코드 강제 규칙을 차례로 적용한다."""
        by_id = {item["id"]: item for item in object_to_items(judged)}
        items = [by_id[criterion_id] for unit in units for criterion_id in unit.criterion_ids]
        for item in items:
            item["evidence"] = unescape_data(item["evidence"]).strip()
            item["reasoning"] = unescape_data(item["reasoning"]).strip()
            item["llm_observed"] = item["observed"]
        apply_evidence_check(items, self.criteria_sources(answers, request), cfg)
        self.adjust_basis(items, turns, answers)
        apply_situational_cap(items, cfg)
        evaded = {
            turn.probe_id
            for turn in turns
            if turn.kind is QuestionKind.FOLLOW_UP and turn.precheck is PrecheckResult.EVASIVE
        }
        for item in items:
            # 꼬리질문 답변만 회피하면 그 질문이 노린 준거를 none으로 둔다 (01_common 10-3).
            if item["id"] in evaded:
                item["observed"] = ObservedLevel.NONE
        self.force_levels(items, request)
        return items

    def _respond(
        self,
        request: R,
        bundle: RubricBundle,
        units: Sequence[Unit],
        *,
        feedback: Feedback,
        items: Sequence[Mapping[str, Any]] = (),
        delivery: Sequence[DeliveryJudgment] = (),
        zero_reason: ZeroReason | None = None,
        blind_violations: Sequence[str] = (),
        warnings: Sequence[str] = (),
        meta: LlmMeta | None = None,
    ) -> ThreadEvaluationResponse:
        cfg = bundle.scoring
        observed = {item["id"]: item["observed"] for item in items}
        unit_values: dict[str, list[Fraction]] = {
            unit.unit_id: cfg.measured_values(observed[item] for item in unit.criterion_ids if item in observed)
            for unit in units
        }
        score = question_score(
            cfg, bundle.task.weights, unit_values, [item.level for item in delivery], zero_reason=zero_reason
        )
        logger.info(
            "thread_done requestId=%s interviewType=%s questionId=%s status=%s zeroReason=%s",
            request.request_id,
            self.interview_type,
            request.thread.main_question_id,
            score.status,
            zero_reason,
        )
        unit_of = {item: unit.unit_id for unit in units for item in unit.criterion_ids}
        return ThreadEvaluationResponse(
            request_id=request.request_id,
            main_question_id=request.thread.main_question_id,
            rubric_version=bundle.version,
            status=score_status(score.status),
            criteria=[
                CriterionJudgment(
                    criterion_id=item["id"],
                    unit_id=unit_of[item["id"]],
                    observed=item["observed"],
                    original_observed=item["llm_observed"],
                    basis=item["basis"],
                    evidence=item["evidence"],
                    evidence_flag=item["evidence_flag"],
                    reasoning=item["reasoning"],
                )
                for item in items
            ],
            delivery=list(delivery),
            scores=thread_scores(
                cfg, score, unit_values, {unit.unit_id: len(unit.criterion_ids) for unit in units}, zero_reason
            ),
            feedback=feedback,
            blind_violations=list(blind_violations),
            warnings=list(warnings),
            llm=meta,
        )


def _target_units(thread: Thread, bundle: RubricBundle) -> list[Unit]:
    meta = thread.rubric_meta
    units = [unit for unit in bundle.task.job_competencies if unit.unit_id in meta.target_unit_ids]
    if len(units) != len(set(meta.target_unit_ids)):
        raise AppError(ErrorCode.INVALID_INPUT, "평가 기준에 없는 능력단위다")
    if not set(meta.target_criteria_ids) <= {item for unit in units for item in unit.criterion_ids}:
        raise AppError(ErrorCode.INVALID_INPUT, "목표 단위에 없는 준거다")
    return units


def evasive_feedback(goal: str, intent: str) -> Feedback:
    """_feedback_rules의 0점 답변 규칙에 맞춘 문장. 모를 때 말하는 법은 99 Q-R2 기본안이다."""
    return EMPTY_FEEDBACK.model_copy(
        update={
            "summary": f"이 질문은 {josa(goal, '을/를')} 보여 줄 기회였습니다.",
            "improvements": ["바로 떠오르지 않으면 관련해서 해 본 일이나 아는 개념부터 말하고 이어 가 보세요."],
            "question_intent": intent.strip(),
            "better_answer_direction": "작은 경험이라도 당시 상황과 본인이 한 일, 결과를 순서대로 말해 보세요.",
        }
    )


def unscored(reason: str) -> Feedback:
    return EMPTY_FEEDBACK.model_copy(update={"summary": f"{reason} 이 질문은 평가하지 않았습니다."})
