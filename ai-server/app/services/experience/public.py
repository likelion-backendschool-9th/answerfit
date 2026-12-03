"""공기업 경험면접의 답변 점검과 최종 판정. 프롬프트는 기준 소유자의 원본(app/prompts/public)을 그대로 쓴다.

요청·응답 계약은 사기업과 같다. 원본의 추가 질문 선택(next_action)과 사후 검사·점수 계산을 이 계약에 맞춰 옮겼다.
"""

import asyncio
import logging
from collections.abc import Mapping, Sequence
from fractions import Fraction
from typing import Any

from app.core.errors import AppError, ErrorCode
from app.core.providers import LLMTask
from app.domain.evidence import apply_evidence_check
from app.domain.feedback import has_score_words
from app.domain.precheck import precheck
from app.domain.schema_builder import object_to_items
from app.domain.scoring import question_score
from app.domain.text import escape_data, normalize_terms, unescape_data
from app.enums import (
    AnswerBasis,
    CompanyType,
    FollowUpType,
    InterviewType,
    NextAction,
    ObservedLevel,
    PrecheckResult,
)
from app.prompts.base import RenderedPrompt
from app.prompts.blocks import shuffle_seed
from app.prompts.public import experience as prompts
from app.prompts.public.common import NOT_MEASURED, PROMPT_VERSION
from app.rubrics.models import RubricBundle
from app.rubrics.public_experience import PublicExperience, load_public_experience
from app.rubrics.registry import RubricRegistry
from app.schemas.base import LlmMeta
from app.schemas.experience import ExperienceThreadRequest, TurnCheckResponse
from app.schemas.scoring import ZeroReason
from app.schemas.threads import (
    CriterionJudgment,
    Feedback,
    FollowUp,
    RubricMeta,
    ThreadEvaluationResponse,
    Turn,
    TurnCheckRequest,
)
from app.services.feedback import bad_fields, clean_feedback, parse_feedback
from app.services.judgment import require_single_thread
from app.services.llm_runner import LLMRunner, total_meta
from app.services.scoring_service import score_status, thread_scores
from app.services.thread_evaluator import EMPTY_FEEDBACK, evasive_feedback, unscored

logger = logging.getLogger(__name__)

EVIDENCE_PROMPT_ID = "public_exp_evidence_check"
THREAD_PROMPT_ID = "public_exp_thread_evaluation"
# 원본 next_action의 순서표
FRAME_PRIORITY = ("action", "judgment", "result", "role", "background", "reflection")
GAP_PRIORITY = ("team_only", "timeline_conflict", "tools_only", "metric_only", "blame_others")
# 원본은 fallback_used 플래그로 한 번만 묻는다. 요청에는 이미 물은 ID 목록만 오므로 이 ID로 대신한다.
FALLBACK_PROBE = "FALLBACK"


def _prompt(prompt_id: str, text: str, bundle: RubricBundle) -> RenderedPrompt:
    """원본 프롬프트는 지시와 데이터가 한 덩어리라 사용자 메시지 하나로 보낸다."""
    return RenderedPrompt(prompt_id, PROMPT_VERSION, "", text, bundle.version)


def _main_unit(meta: RubricMeta, data: PublicExperience) -> dict[str, Any]:
    """공기업 주 질문은 직무 능력단위 하나를 목표로 한다(질문 생성기가 주 단위만 남긴다)."""
    job_ids = {unit_id for ids in data.tracks.values() for unit_id in ids}
    if len(meta.target_unit_ids) != 1 or meta.target_unit_ids[0] not in job_ids:
        raise AppError(ErrorCode.INVALID_INPUT, "공기업 경험면접은 직무 능력단위 하나를 목표로 한다")
    unit = data.unit(meta.target_unit_ids[0])
    if not set(meta.target_criteria_ids) <= set(prompts.criterion_ids(unit)):
        raise AppError(ErrorCode.INVALID_INPUT, "목표 단위에 없는 준거다")
    return unit


def next_probe(
    unit: dict[str, Any], check: Mapping[str, Any], asked: Sequence[str], guide: dict[str, Any]
) -> tuple[str, str] | None:
    """원본 next_action의 3~5단계. (probe_id, 질문) 또는 더 물을 게 없으면 None."""
    neutral = {gap["gap"]: gap for gap in guide["neutral_probes"]}
    for gap in GAP_PRIORITY:
        probe_id = f"GAP-{gap}"
        if gap in check["gaps"] and gap in neutral and probe_id not in asked:
            return probe_id, neutral[gap]["question"]
    for wanted in ("missing", "vague"):
        for slot in FRAME_PRIORITY:
            if check["frame"][slot]["status"] != wanted:
                continue
            for probe in _probe_candidates(unit, guide, slot):
                if probe["pid"] not in asked:
                    return probe["pid"], probe["text"]
    if not any(probe_id.startswith("DEEP-") for probe_id in asked):
        for probe in _deepen_candidates(unit, guide):
            return probe["pid"], probe["text"]
    return None


def _probe_candidates(unit: dict[str, Any], guide: dict[str, Any], slot: str) -> list[dict[str, str]]:
    """원본과 같다. 서류로 만든 주 질문은 은행의 심층 질문 목록이 없어 능력단위 공통 풀부터 쓴다."""
    ncs = [probe for probe in unit["probe_pool"] if prompts.NCS_SLOT_TO_FRAME.get(probe["slot"]) == slot]
    common = guide["common_questions"].get(slot)
    return ncs + ([{"pid": f"COMMON-{slot}", "slot": slot, "text": common}] if common else [])


def _deepen_candidates(unit: dict[str, Any], guide: dict[str, Any]) -> list[dict[str, str]]:
    area = prompts.area_for(guide, unit)
    questions, tag = (area["followups"], area["code"]) if area else ([], "AREA")
    return [{"pid": f"DEEP-{tag}-{i}", "slot": "deepen", "text": text} for i, text in enumerate(questions, 1)]


class PublicTurnChecker:
    def __init__(self, runner: LLMRunner, rubrics: RubricRegistry, max_stt_retries: int) -> None:
        self._runner = runner
        self._rubrics = rubrics
        self._max_stt_retries = max_stt_retries

    async def check(self, request: TurnCheckRequest) -> TurnCheckResponse:
        bundle = self._rubrics.get(InterviewType.EXPERIENCE, CompanyType.PUBLIC)
        data = load_public_experience()
        unit = _main_unit(request.main_question.rubric_meta, data)
        turns = [*request.previous_turns, request.current_turn]
        require_single_thread(request.main_question.question_id, turns)
        answers = [normalize_terms(turn.answer_text, bundle.stt_glossary) for turn in turns]

        result = precheck(answers[-1], request.current_turn.kind, bundle.precheck, InterviewType.EXPERIENCE)
        check: dict[str, Any] | None = None
        meta: LlmMeta | None = None
        if result is PrecheckResult.VALID:
            text = prompts.render_evidence_checker(data.guide, unit, _conversation(turns, answers))
            run = await self._runner.run(
                LLMTask.TURN_CHECK,
                _prompt(EVIDENCE_PROMPT_ID, text, bundle),
                prompts.EXP_EVIDENCE_CHECKER_SCHEMA,
                request_id=str(request.request_id),
            )
            check, meta = run.data, run.meta
            if check["evasive"]:
                result = PrecheckResult.EVASIVE
            elif check["no_experience"]:
                result = PrecheckResult.NO_EXPERIENCE

        action, follow_up = self._decide(request, result, check, unit, data)
        logger.info(
            "public_exp_turn requestId=%s questionId=%s precheck=%s action=%s probeId=%s",
            request.request_id,
            request.current_turn.question_id,
            result,
            action,
            follow_up.probe_id if follow_up else None,
        )
        return TurnCheckResponse(
            request_id=request.request_id,
            precheck=result,
            observations=[],
            missing_criteria_ids=[],
            recommended_action=action,
            follow_up=follow_up,
            llm=meta,
        )

    def _decide(
        self,
        request: TurnCheckRequest,
        result: PrecheckResult,
        check: Mapping[str, Any] | None,
        unit: dict[str, Any],
        data: PublicExperience,
    ) -> tuple[NextAction, FollowUp | None]:
        """원본 next_action. 다시 말해 달라는 요청은 사기업처럼 RETRY_STT로 Spring에 맡긴다."""
        if result is PrecheckResult.STT_NOISE:
            retry = request.stt_retry_count < self._max_stt_retries
            return (NextAction.RETRY_STT if retry else NextAction.NEXT_MAIN), None
        asked = request.asked_probe_ids
        if result in (PrecheckResult.EVASIVE, PrecheckResult.OFF_TOPIC) or request.follow_up_count >= data.max_probes:
            return NextAction.NEXT_MAIN, None
        hypothetical = check is not None and check["hypothetical_only"]
        if result is PrecheckResult.NO_EXPERIENCE or hypothetical:
            if FALLBACK_PROBE in asked:
                return NextAction.NEXT_MAIN, None
            no_experience = result is PrecheckResult.NO_EXPERIENCE
            text = prompts.NO_EXPERIENCE_FALLBACK if no_experience else prompts.HYPOTHETICAL_FOLLOWUP
            return NextAction.FOLLOW_UP, _follow_up(FALLBACK_PROBE, text)
        probe = next_probe(unit, check, asked, data.guide) if check is not None else None
        if probe is None:
            return NextAction.NEXT_MAIN, None
        return NextAction.FOLLOW_UP, _follow_up(*probe)


def _conversation(turns: Sequence[Turn], answers: Sequence[str]) -> list[dict[str, str]]:
    """원본 프롬프트의 대화 형식: 면접관 질문과 지원자 답변(STT)."""
    return [
        {"question": escape_data(turn.text), "answer": escape_data(answer)}
        for turn, answer in zip(turns, answers, strict=True)
    ]


def _follow_up(probe_id: str, text: str) -> FollowUp:
    return FollowUp(type=FollowUpType.PROBE, probe_id=probe_id, target_criterion_id=None, text=text)


class PublicThreadEvaluator:
    def __init__(self, runner: LLMRunner, rubrics: RubricRegistry, timeout_s: float) -> None:
        self._runner = runner
        self._rubrics = rubrics
        self._timeout_s = timeout_s

    async def evaluate(self, request: ExperienceThreadRequest) -> ThreadEvaluationResponse:
        try:
            async with asyncio.timeout(self._timeout_s):
                return await self._evaluate(request)
        except TimeoutError as exc:
            logger.warning("public_thread_timeout requestId=%s", request.request_id)
            raise AppError(ErrorCode.LLM_TIMEOUT, "최종 판정 시간이 초과되었다") from exc

    async def _evaluate(self, request: ExperienceThreadRequest) -> ThreadEvaluationResponse:
        bundle = self._rubrics.get(InterviewType.EXPERIENCE, CompanyType.PUBLIC)
        data = load_public_experience()
        thread = request.thread
        require_single_thread(thread.main_question_id, thread.turns)
        unit = _main_unit(thread.rubric_meta, data)
        main = thread.turns[0].precheck
        if main is PrecheckResult.EVASIVE:
            goal = thread.intent.strip().rstrip(".") or "본인의 경험"
            feedback = evasive_feedback(goal, thread.intent)
            return self._respond(request, bundle, unit, feedback=feedback, zero_reason="EVASIVE")
        if main is PrecheckResult.STT_NOISE:
            return self._respond(request, bundle, unit, feedback=unscored("답변 음성을 알아듣지 못해"))
        if main is PrecheckResult.NO_EXPERIENCE and not any(t.precheck is PrecheckResult.VALID for t in thread.turns):
            return self._respond(request, bundle, unit, feedback=unscored("관련 경험이 없다고 답해"))

        turns = [turn for turn in thread.turns if turn.precheck is not PrecheckResult.STT_NOISE]
        answers = [normalize_terms(turn.answer_text, bundle.stt_glossary) for turn in turns]
        conversation = _conversation(turns, answers)
        seed = shuffle_seed(thread.main_question_id, PROMPT_VERSION)
        text = prompts.render_thread_evaluator(data.bank, data.guide, unit, conversation, seed)
        schema = prompts.thread_evaluator_schema(unit, data.guide)

        metas: list[LlmMeta] = []
        raw: dict[str, Any] = {}
        feedback = EMPTY_FEEDBACK
        # 피드백에 점수 표현이 있으면 판정과 피드백이 어긋나지 않게 전체를 한 번 다시 받는다(사기업과 같다).
        while not metas or (len(metas) == 1 and bad_fields(feedback, has_score_words)):
            run = await self._runner.run(
                LLMTask.THREAD_EVALUATION,
                _prompt(THREAD_PROMPT_ID, text, bundle),
                schema,
                request_id=str(request.request_id),
            )
            metas.append(run.meta)
            raw = run.data
            feedback = _feedback(raw, thread.intent)
        feedback, warnings = clean_feedback(feedback, has_score_words)

        items = [] if raw["not_assessable"] else _judge(raw, answers, data)
        return self._respond(
            request,
            bundle,
            unit,
            feedback=feedback,
            items=items,
            blind_violations=[unescape_data(item) for item in raw["blind_violations"]],
            warnings=warnings,
            meta=total_meta(metas),
        )

    def _respond(
        self,
        request: ExperienceThreadRequest,
        bundle: RubricBundle,
        unit: dict[str, Any],
        *,
        feedback: Feedback,
        items: Sequence[Mapping[str, Any]] = (),
        zero_reason: ZeroReason | None = None,
        blind_violations: Sequence[str] = (),
        warnings: Sequence[str] = (),
        meta: LlmMeta | None = None,
    ) -> ThreadEvaluationResponse:
        cfg = bundle.scoring
        unit_id = unit["unit_id"]
        # 미측정(not_observed)은 비율에서 뺀다. 측정된 준거가 없으면 점수를 매기지 않는다(원본 '보류').
        unit_values = {unit_id: cfg.measured_values(item["observed"] for item in items)}
        score = question_score(cfg, {unit_id: Fraction(1)}, unit_values, [], zero_reason=zero_reason)
        return ThreadEvaluationResponse(
            request_id=request.request_id,
            main_question_id=request.thread.main_question_id,
            rubric_version=bundle.version,
            status=score_status(score.status),
            criteria=[
                CriterionJudgment(
                    criterion_id=item["id"],
                    unit_id=unit_id,
                    observed=item["observed"],
                    original_observed=item["llm_observed"],
                    basis=item["basis"],
                    evidence=item["evidence"],
                    evidence_flag=item["evidence_flag"],
                    reasoning=item["reasoning"],
                )
                for item in items
            ],
            delivery=[],
            scores=thread_scores(cfg, score, unit_values, {unit_id: len(prompts.criterion_ids(unit))}, zero_reason),
            feedback=feedback,
            blind_violations=list(blind_violations),
            warnings=list(warnings),
            llm=meta,
        )


def _feedback(raw: Mapping[str, Any], intent: str) -> Feedback:
    """원본 피드백 필드를 사기업 계약에 맞춘다. 원본에 없는 요약·학습 키워드는 비운다."""
    fields = ("strengths", "improvements", "not_verified", "better_answer_direction")
    parsed = parse_feedback(Feedback, {**EMPTY_FEEDBACK.model_dump(), **{name: raw[name] for name in fields}})
    return parsed.model_copy(update={"question_intent": intent.strip()})


def _judge(raw: Mapping[str, Any], answers: Sequence[str], data: PublicExperience) -> list[dict[str, Any]]:
    """원본 postprocess_thread: 근거를 답변 원문과 대조한다. 원본의 not_measured는 계약의 not_observed다."""
    basis = AnswerBasis.HYPOTHETICAL if raw["evidence_status"] == "hypothetical" else AnswerBasis.ACTUAL
    items = object_to_items(raw["criteria"])
    for item in items:
        level = item["observed"]
        item["observed"] = ObservedLevel.NOT_OBSERVED if level == NOT_MEASURED else ObservedLevel(level)
        item["llm_observed"] = item["observed"]
        item["evidence"] = unescape_data(item["evidence"]).strip()
        item["reasoning"] = unescape_data(item["reasoning"]).strip()
        item["basis"] = basis
    apply_evidence_check(items, answers, data.scoring)
    return items
