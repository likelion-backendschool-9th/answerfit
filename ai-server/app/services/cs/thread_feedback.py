"""저장된 턴 판정을 합쳐 스레드 점수를 계산하고 코멘트를 만든다. LLM은 판정을 바꾸지 못한다."""

import asyncio
import logging
from collections.abc import Sequence
from dataclasses import dataclass
from fractions import Fraction

from app.core.errors import AppError, ErrorCode
from app.core.providers import LLMTask
from app.domain.scoring import GRADES, OBSERVED_ORDER, QuestionScore, ScoreConfig, question_score
from app.domain.text import normalize_terms
from app.enums import InterviewType, ObservedLevel, PrecheckResult, QuestionKind
from app.prompts.cs import feedback_prompt, feedback_schema
from app.rubrics.models import RubricBundle
from app.rubrics.registry import RubricRegistry
from app.schemas.base import LlmMeta
from app.schemas.cs import (
    CsFeedback,
    CsJudgedTurn,
    CsJudgment,
    CsThread,
    CsThreadFeedbackRequest,
    CsThreadFeedbackResponse,
    MergedCriterion,
    ThreadKeywords,
)
from app.schemas.scoring import ZeroReason
from app.services.cs.followup_policy import TARGET_CRITERIA
from app.services.cs.keyword_scoring import KEYWORD_UNIT, unspoken
from app.services.feedback import bad_fields, clean_feedback, parse_feedback
from app.services.judgment import require_single_thread
from app.services.llm_runner import LLMRunner, total_meta
from app.services.scoring_service import score_status, thread_scores

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class _Merged:
    """value는 합친 값이고 측정된 판정이 없으면 None이다."""

    criterion: MergedCriterion
    value: Fraction | None


class CsThreadFeedback:
    def __init__(self, runner: LLMRunner, rubrics: RubricRegistry, timeout_s: float) -> None:
        self._runner = runner
        self._rubrics = rubrics
        self._timeout_s = timeout_s

    async def create(self, request: CsThreadFeedbackRequest) -> CsThreadFeedbackResponse:
        try:
            async with asyncio.timeout(self._timeout_s):
                return await self._create(request)
        except TimeoutError as exc:
            logger.warning("cs_thread_timeout requestId=%s", request.request_id)
            raise AppError(ErrorCode.LLM_TIMEOUT, "코멘트 생성 시간이 초과되었다") from exc

    async def _create(self, request: CsThreadFeedbackRequest) -> CsThreadFeedbackResponse:
        bundle = self._rubrics.get(InterviewType.CS, request.company_type)
        thread = request.thread
        require_single_thread(thread.main_question_id, thread.turns)
        main = thread.turns[0]
        if main.precheck is PrecheckResult.EVASIVE:
            keywords = ThreadKeywords(matched=[], missing=thread.keywords, ratio=0, late_matched=[])
            score = _score(bundle, [], (), "EVASIVE")
            return _respond(request, bundle, score, _evasive_feedback(thread), keywords=keywords, zero_reason="EVASIVE")
        if main.precheck is PrecheckResult.STT_NOISE:
            return _respond(request, bundle, _score(bundle, [], (), None), _noise_feedback())

        turns = [turn for turn in thread.turns if turn.precheck is not PrecheckResult.STT_NOISE]
        _require_judgments(turns, bundle)
        judgment = main.judgment
        # _require_judgments가 확인한 뒤다.
        assert judgment is not None and judgment.keywords is not None
        is_off_topic = main.precheck is PrecheckResult.OFF_TOPIC or judgment.off_topic
        zero_reason: ZeroReason | None = "OFF_TOPIC" if is_off_topic else None
        merged = _merge(turns, judgment, bundle)
        score = _score(bundle, merged, [item.level for item in judgment.delivery], zero_reason)

        answers = [normalize_terms(turn.answer_text, bundle.stt_glossary) for turn in turns]
        missing = judgment.keywords.missing
        still_missing = unspoken(missing, answers[1:])
        keywords = ThreadKeywords(
            matched=judgment.keywords.matched,
            missing=missing,
            ratio=judgment.keywords.ratio,
            late_matched=[keyword for keyword in missing if keyword not in still_missing],
        )
        feedback, warnings, meta = await self._comment(request, bundle, turns, answers, merged, keywords, score)
        return _respond(
            request,
            bundle,
            score,
            feedback,
            merged=merged,
            keywords=keywords,
            zero_reason=zero_reason,
            warnings=warnings,
            meta=meta,
        )

    async def _comment(
        self,
        request: CsThreadFeedbackRequest,
        bundle: RubricBundle,
        turns: Sequence[CsJudgedTurn],
        answers: Sequence[str],
        merged: Sequence[_Merged],
        keywords: ThreadKeywords,
        score: QuestionScore,
    ) -> tuple[CsFeedback, list[str], LlmMeta]:
        """점수·등급 표현이 있으면 한 번 다시 만들고, 그래도 남으면 그 문장을 지운다."""
        thread = request.thread
        judgments = [turn.judgment for turn in turns if turn.judgment is not None]
        metas: list[LlmMeta] = []
        feedback = _EMPTY_FEEDBACK
        while not metas or (len(metas) == 1 and bad_fields(feedback)):
            prompt = feedback_prompt(
                bundle,
                category=thread.category,
                question=thread.text,
                model_answer=thread.model_answer,
                matched=keywords.matched,
                missing=keywords.missing,
                late_matched=keywords.late_matched,
                levels=[(item.criterion.criterion_id, item.criterion.observed) for item in merged],
                evidences=_evidences(judgments),
                misconceptions=[text for judgment in judgments for text in judgment.misconceptions],
                conversation=[(turn.kind, turn.text, answer) for turn, answer in zip(turns, answers, strict=True)],
                is_off_topic=score.zero_reason is not None,
                is_excellent=score.job == bundle.scoring.level_score[GRADES[0]],
                is_retry=bool(metas),
            )
            run = await self._runner.run(
                LLMTask.CS_FEEDBACK, prompt, feedback_schema(), request_id=str(request.request_id)
            )
            metas.append(run.meta)
            feedback = parse_feedback(CsFeedback, run.data)
        feedback, warnings = clean_feedback(feedback)
        return feedback, warnings, total_meta(metas)


_EMPTY_FEEDBACK = CsFeedback(
    summary="", strengths=[], improvements=[], interviewer_tip="", better_answer_direction="", study_keywords=[]
)


def _require_judgments(turns: Sequence[CsJudgedTurn], bundle: RubricBundle) -> None:
    """회피한 턴을 뺀 모든 턴에 평가 기준과 맞는 판정이 있어야 한다."""
    every = {item for unit in bundle.task.job_competencies for item in unit.criterion_ids}
    keyword_ids = {
        item for unit in bundle.task.job_competencies if unit.unit_id == KEYWORD_UNIT for item in unit.criterion_ids
    }
    for turn in turns:
        if turn.precheck is PrecheckResult.EVASIVE:
            continue
        if turn.judgment is None:
            raise AppError(ErrorCode.INVALID_INPUT, f"턴 판정이 없다(questionId={turn.question_id})")
        is_main = turn.kind is QuestionKind.MAIN
        ids = {item.criterion_id for item in turn.judgment.criteria}
        if ids != (every if is_main else every - keyword_ids) or (is_main and turn.judgment.keywords is None):
            raise AppError(ErrorCode.INVALID_INPUT, f"턴 판정이 평가 기준과 다르다(questionId={turn.question_id})")


def _merge(turns: Sequence[CsJudgedTurn], main: CsJudgment, bundle: RubricBundle) -> list[_Merged]:
    """키워드 준거는 메인 턴 값만 쓰고, 나머지는 측정된 모든 턴을 합친다 (20_cs 4-2)."""
    merged = []
    for unit in bundle.task.job_competencies:
        for criterion_id in unit.criterion_ids:
            if unit.unit_id == KEYWORD_UNIT:
                levels = _levels([main], criterion_id)
            else:
                levels = [level for turn in turns for level in _turn_levels(turn, criterion_id)]
            value = bundle.scoring.merge(levels) if levels else None
            criterion = MergedCriterion(
                criterion_id=criterion_id,
                unit_id=unit.unit_id,
                observed=_observed(value, bundle.scoring),
                merged_from=levels,
            )
            merged.append(_Merged(criterion, value))
    return merged


def _turn_levels(turn: CsJudgedTurn, criterion_id: str) -> list[ObservedLevel]:
    if turn.precheck is not PrecheckResult.EVASIVE:
        return _levels([turn.judgment] if turn.judgment is not None else [], criterion_id)
    # 꼬리질문 답변을 회피하면 그 질문이 노린 준거를 none으로 넣는다.
    targets = TARGET_CRITERIA.get(turn.follow_up_type, ()) if turn.follow_up_type is not None else ()
    return [ObservedLevel.NONE] if criterion_id in targets else []


def _levels(judgments: Sequence[CsJudgment], criterion_id: str) -> list[ObservedLevel]:
    """미측정은 뺀다."""
    return [
        item.observed
        for judgment in judgments
        for item in judgment.criteria
        if item.criterion_id == criterion_id and item.observed is not ObservedLevel.NOT_OBSERVED
    ]


def _observed(value: Fraction | None, cfg: ScoreConfig) -> ObservedLevel:
    """표시용 수준. 합친 값이 두 수준 사이면 낮은 쪽이다. 점수는 합친 값으로 계산한다."""
    if value is None:
        return ObservedLevel.NOT_OBSERVED
    return next(ObservedLevel(level) for level in OBSERVED_ORDER if cfg.value(level) <= value)


def _unit_values(bundle: RubricBundle, merged: Sequence[_Merged]) -> dict[str, list[Fraction]]:
    return {
        unit.unit_id: [
            item.value for item in merged if item.criterion.unit_id == unit.unit_id and item.value is not None
        ]
        for unit in bundle.task.job_competencies
    }


def _score(
    bundle: RubricBundle, merged: Sequence[_Merged], delivery: Sequence[str], zero_reason: ZeroReason | None
) -> QuestionScore:
    return question_score(
        bundle.scoring, bundle.task.weights, _unit_values(bundle, merged), delivery, zero_reason=zero_reason
    )


def _evidences(judgments: Sequence[CsJudgment]) -> list[tuple[str, str]]:
    return [(item.criterion_id, item.evidence) for judgment in judgments for item in judgment.criteria if item.evidence]


def _respond(
    request: CsThreadFeedbackRequest,
    bundle: RubricBundle,
    score: QuestionScore,
    feedback: CsFeedback,
    *,
    merged: Sequence[_Merged] = (),
    keywords: ThreadKeywords | None = None,
    zero_reason: ZeroReason | None = None,
    warnings: Sequence[str] = (),
    meta: LlmMeta | None = None,
) -> CsThreadFeedbackResponse:
    thread = request.thread
    logger.info(
        "cs_thread requestId=%s questionId=%s status=%s zeroReason=%s",
        request.request_id,
        thread.main_question_id,
        score.status,
        zero_reason,
    )
    totals = {unit.unit_id: len(unit.criterion_ids) for unit in bundle.task.job_competencies}
    return CsThreadFeedbackResponse(
        request_id=request.request_id,
        main_question_id=thread.main_question_id,
        rubric_version=bundle.version,
        status=score_status(score.status),
        criteria=[item.criterion for item in merged],
        keywords=keywords,
        similarity=thread.turns[0].similarity,
        scores=thread_scores(bundle.scoring, score, _unit_values(bundle, merged), totals, zero_reason),
        feedback=feedback,
        warnings=list(warnings),
        llm=meta,
    )


def _evasive_feedback(thread: CsThread) -> CsFeedback:
    """_feedback_rules의 0점 답변 규칙에 맞춘 문장. 모를 때 말하는 법은 99 Q-R2 기본안이다."""
    return _EMPTY_FEEDBACK.model_copy(
        update={
            "summary": f"이 질문은 {thread.category}의 핵심 개념을 보여 줄 기회였습니다.",
            "improvements": ["바로 떠오르지 않으면 관련해서 아는 개념부터 말하고 거기서 이어 가 보세요."],
            "interviewer_tip": (
                f"면접관 가이드: {thread.category}의 핵심 개념을 이해하는지 확인하는 질문입니다. "
                f"모범답안: {thread.model_answer}"
            ),
            "better_answer_direction": "정의를 먼저 말하고, 왜 그렇게 동작하는지 원리를 이어서 설명해 보세요.",
            "study_keywords": thread.keywords,
        }
    )


def _noise_feedback() -> CsFeedback:
    return _EMPTY_FEEDBACK.model_copy(update={"summary": "답변 음성을 알아듣지 못해 이 질문은 평가하지 않았습니다."})
