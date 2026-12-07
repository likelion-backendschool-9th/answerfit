"""공기업 PT 면접의 질의응답 질문 생성과 최종 판정. 프롬프트는 원본(app/prompts/public/pt.py)을 그대로 쓴다.

요청·응답 계약은 사기업 PT와 같다. 원본 흐름(발표 판정 → 후속 질문 생성 → 답변마다 판정)을 이 계약에 맞춰 나눴다.
- 질문 생성: 발표를 판정해 덜 드러난 평가준거를 고르고, 그 준거를 확인하는 질문을 만든다.
- 최종 판정: 발표를 다시 판정하고, 질의응답 답변을 하나씩 판정해 준거마다 합친다(merge_policy).
  발표 판정을 Spring에 저장하지 않고 다시 부르는 것은 Spring의 발표 문항 계약(rubricMeta)을 바꾸지 않으려는 것이다.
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
from app.domain.schema_builder import object_to_items
from app.domain.scoring import question_score, to_fraction
from app.domain.text import escape_data, unescape_data
from app.enums import AnswerBasis, CompanyType, InterviewType, ObservedLevel, PrecheckResult, QuestionKind
from app.prompts.base import RenderedPrompt
from app.prompts.public import pt as prompts
from app.prompts.public.common import NOT_APPLICABLE, PROMPT_VERSION
from app.rubrics.models import RubricBundle
from app.rubrics.public_pt import PublicPt, load_public_pt, units
from app.rubrics.registry import RubricRegistry
from app.schemas.base import LlmMeta
from app.schemas.pt import (
    PRESENTATION_LIMIT_SECONDS,
    PtQuestion,
    PtQuestionSetRequest,
    PtQuestionSetResponse,
    PtTask,
    PtTaskList,
    PtTaskListRequest,
    PtThreadRequest,
)
from app.schemas.scoring import ZeroReason
from app.schemas.threads import CriterionJudgment, Feedback, JudgedTurn, RubricMeta, ThreadEvaluationResponse
from app.services.feedback import clean_feedback, parse_feedback
from app.services.judgment import require_single_thread
from app.services.llm_runner import LLMRunner, RunResult, total_meta
from app.services.scoring_service import score_status, thread_scores
from app.services.thread_evaluator import EMPTY_FEEDBACK, unscored

logger = logging.getLogger(__name__)

PRESENTATION_PROMPT_ID = "public_pt_presentation_evaluation"
QUESTION_PROMPT_ID = "public_pt_question_generation"
QA_PROMPT_ID = "public_pt_qa_evaluation"
GENERAL = "GENERAL"
MAX_QUESTION_CHARS = 500
# Spring은 질의응답 질문의 의도를 판정 요청에 다시 보내지 않는다.
DEFAULT_INTENT = "발표에서 말한 내용을 실제로 어떻게 수행할지 확인"


def offered_tasks(request: PtTaskListRequest) -> PtTaskList:
    """회원에게 후보로 보여 줄 과제. Spring이 회차를 만들 때 이 중 3개를 고른다."""
    return PtTaskList(
        request_id=request.request_id,
        tasks=[
            PtTask(
                task_id=task["id"],
                track=task["track"],
                title=task["title"],
                instruction=task["instruction"],
                background=task["background"],
                artifact=task["requires_artifact"],
            )
            for task in load_public_pt().offered
        ],
    )


def _task(data: PublicPt, task_id: str | None) -> dict[str, Any]:
    try:
        return data.task(task_id or "")
    except KeyError as exc:
        raise AppError(ErrorCode.INVALID_INPUT, f"알 수 없는 공기업 PT 과제다: {task_id}") from exc


def _prompt(prompt_id: str, text: str, bundle: RubricBundle) -> RenderedPrompt:
    """원본 프롬프트는 지시와 데이터가 한 덩어리라 사용자 메시지 하나로 보낸다."""
    return RenderedPrompt(prompt_id, PROMPT_VERSION, "", text, bundle.version)


async def _judge_presentation(
    runner: LLMRunner,
    bundle: RubricBundle,
    data: PublicPt,
    task: dict[str, Any],
    request: PtQuestionSetRequest | PtThreadRequest,
    transcript: str,
) -> RunResult:
    text = prompts.render_evaluator(
        data.data,
        task,
        escape_data(transcript),
        request.presentation_seconds,
        limit_sec=PRESENTATION_LIMIT_SECONDS,
        memo=escape_data(request.memo),
    )
    return await runner.run(
        LLMTask.THREAD_EVALUATION,
        _prompt(PRESENTATION_PROMPT_ID, text, bundle),
        prompts.presentation_schema(task, data.data),
        request_id=str(request.request_id),
    )


class PublicPtQuestionGenerator:
    def __init__(self, runner: LLMRunner, rubrics: RubricRegistry) -> None:
        self._runner = runner
        self._rubrics = rubrics

    async def generate(self, request: PtQuestionSetRequest) -> PtQuestionSetResponse:
        bundle = self._rubrics.get(InterviewType.PT, CompanyType.PUBLIC)
        data = load_public_pt()
        task = _task(data, request.task_id)
        judged = await _judge_presentation(self._runner, bundle, data, task, request, request.presentation)
        presentation = {"criteria": object_to_items(judged.data["criteria"])}
        text = prompts.render_question_generator(
            data.data,
            task,
            escape_data(request.presentation),
            presentation,
            request.question_count,
            memo=escape_data(request.memo),
        )
        run = await self._runner.run(
            LLMTask.PT_QUESTION_GENERATION,
            _prompt(QUESTION_PROMPT_ID, text, bundle),
            prompts.question_generator_schema(task),
            request_id=str(request.request_id),
        )
        task_units = units(task)
        unit_of = {criterion: unit.unit_id for unit in task_units for criterion in unit.criterion_ids}
        questions: list[PtQuestion] = []
        for item in run.data["questions"]:
            text = unescape_data(item["question"]).strip()
            if not text or len(text) > MAX_QUESTION_CHARS or text in {q.text for q in questions}:
                continue
            criterion = item["target_criterion_id"]
            questions.append(
                PtQuestion(
                    text=text,
                    # 일반 질문(GENERAL)은 준거가 없어 과제의 첫 능력단위로 둔다.
                    target_unit_id=unit_of.get(criterion, task_units[0].unit_id),
                    intent=unescape_data(item["intent"]).strip(),
                    target_criterion_id=criterion if criterion in unit_of else None,
                )
            )
        if not questions:
            raise AppError(ErrorCode.QUESTION_GENERATION_FAILED, "PT 질문을 만들지 못했다", retryable=True)
        meta = RubricMeta(
            target_unit_ids=[unit.unit_id for unit in task_units],
            target_criteria_ids=list(unit_of),
        )
        return PtQuestionSetResponse(
            request_id=request.request_id,
            questions=questions[: request.question_count],
            presentation_meta=meta,
            llm=total_meta([judged.meta, run.meta]),
        )


class PublicPtThreadEvaluator:
    def __init__(self, runner: LLMRunner, rubrics: RubricRegistry, timeout_s: float) -> None:
        self._runner = runner
        self._rubrics = rubrics
        self._timeout_s = timeout_s

    async def evaluate(self, request: PtThreadRequest) -> ThreadEvaluationResponse:
        try:
            async with asyncio.timeout(self._timeout_s):
                return await self._evaluate(request)
        except TimeoutError as exc:
            logger.warning("public_pt_thread_timeout requestId=%s", request.request_id)
            raise AppError(ErrorCode.LLM_TIMEOUT, "최종 판정 시간이 초과되었다") from exc

    async def _evaluate(self, request: PtThreadRequest) -> ThreadEvaluationResponse:
        bundle = self._rubrics.get(InterviewType.PT, CompanyType.PUBLIC)
        data = load_public_pt()
        task = _task(data, request.task_id)
        thread = request.thread
        require_single_thread(thread.main_question_id, thread.turns)
        main = thread.turns[0]
        if main.precheck is PrecheckResult.STT_NOISE:
            return _respond(request, bundle, data, task, feedback=unscored("발표 음성을 알아듣지 못해"))

        # 확인할 준거가 없는 일반 질문의 답은 준거 판정에 합칠 곳이 없어 부르지 않는다.
        # 호출이 적을수록 시간 안에 끝난다.
        criteria = {criterion for unit in units(task) for criterion in unit.criterion_ids}
        answers = [turn for turn in thread.turns if turn.kind is QuestionKind.FOLLOW_UP and turn.probe_id in criteria]
        answers = [turn for turn in answers if turn.precheck is not PrecheckResult.STT_NOISE]
        runs = await asyncio.gather(
            _judge_presentation(self._runner, bundle, data, task, request, main.answer_text),
            *(self._judge_answer(request, bundle, data, task, turn) for turn in answers),
        )
        presentation, qna = runs[0].data, [run.data for run in runs[1:]]
        meta = total_meta([run.meta for run in runs])
        feedback, warnings = clean_feedback(_feedback(presentation, task), has_score_words)
        blind = [unescape_data(item) for item in presentation["blind_violations"]]
        if presentation["off_topic"]:
            return _respond(
                request, bundle, data, task, feedback=feedback, zero_reason="OFF_TOPIC", warnings=warnings, meta=meta
            )

        items = _criteria(presentation, [main.answer_text, request.memo], data)
        for turn, judged in zip(answers, qna, strict=True):
            _add_answer(items, turn, judged, data)
        basic = [_basic_level(item["level"]) for item in presentation["sub_abilities"].values()]
        return _respond(
            request,
            bundle,
            data,
            task,
            feedback=feedback,
            items=list(items.values()),
            basic_levels=basic,
            blind_violations=blind,
            warnings=warnings,
            meta=meta,
        )

    async def _judge_answer(
        self, request: PtThreadRequest, bundle: RubricBundle, data: PublicPt, task: dict[str, Any], turn: JudgedTurn
    ) -> RunResult:
        """Spring은 질의응답 질문이 확인하려던 준거를 probe_id로 돌려준다. 없으면 일반 질문이다."""
        question = {"target_criterion_id": turn.probe_id or GENERAL, "intent": DEFAULT_INTENT, "question": turn.text}
        text = prompts.render_qa_evaluator(data.data, task, question, escape_data(turn.answer_text))
        return await self._runner.run(
            LLMTask.THREAD_EVALUATION,
            _prompt(QA_PROMPT_ID, text, bundle),
            prompts.PT_QA_EVALUATOR_SCHEMA,
            request_id=str(request.request_id),
        )


def _criteria(presentation: Mapping[str, Any], sources: Sequence[str], data: PublicPt) -> dict[str, dict[str, Any]]:
    """발표 판정. 메모에 쓴 코드·도식도 근거가 된다(원본 판정 절차 2단계)."""
    items = object_to_items(presentation["criteria"])
    for item in items:
        item["evidence"] = unescape_data(item["evidence"]).strip()
        item["reasoning"] = unescape_data(item["reasoning"]).strip()
        item["llm_observed"] = item["observed"]
    apply_evidence_check(items, sources, data.scoring)
    return {item["id"]: item for item in items}


def _add_answer(items: dict[str, dict[str, Any]], turn: JudgedTurn, judged: Mapping[str, Any], data: PublicPt) -> None:
    """질의응답 판정을 그 준거의 발표 판정과 합친다. 더 높게 판정된 쪽의 근거를 남긴다(merge_policy max)."""
    criterion = turn.probe_id
    if criterion not in items:
        return
    answer = {
        "id": criterion,
        "observed": ObservedLevel.NONE if judged["evasive"] else judged["observed"],
        "evidence": unescape_data(judged["evidence"]).strip(),
        "reasoning": unescape_data(judged["reasoning"]).strip(),
    }
    answer["llm_observed"] = answer["observed"]
    apply_evidence_check([answer], [turn.answer_text], data.scoring)
    current = items[criterion]
    levels = [current["observed"], answer["observed"]]
    merged = data.scoring.merge(levels)
    if data.scoring.value(answer["observed"]) == merged and data.scoring.value(current["observed"]) != merged:
        items[criterion] = answer


def _basic_level(level: str) -> str:
    """발표 형식상 볼 수 없는 하위능력(not_applicable)은 점수에서 뺀다."""
    return ObservedLevel.NOT_OBSERVED if level == NOT_APPLICABLE else level


def _feedback(presentation: Mapping[str, Any], task: Mapping[str, Any]) -> Feedback:
    """원본 피드백 필드를 사기업 계약에 맞춘다. 발표 구성 평은 요약, 실전 팁은 더 나은 답의 방향이다."""
    raw = {
        **EMPTY_FEEDBACK.model_dump(),
        "summary": presentation["structure_comment"],
        "strengths": presentation["strengths"],
        "improvements": presentation["improvements"],
        "better_answer_direction": presentation["interviewer_tip"],
    }
    return parse_feedback(Feedback, raw).model_copy(update={"question_intent": f"NCS 발표과제: {task['title']}"})


def _respond(
    request: PtThreadRequest,
    bundle: RubricBundle,
    data: PublicPt,
    task: dict[str, Any],
    *,
    feedback: Feedback,
    items: Sequence[Mapping[str, Any]] = (),
    basic_levels: Sequence[str] = (),
    zero_reason: ZeroReason | None = None,
    blind_violations: Sequence[str] = (),
    warnings: Sequence[str] = (),
    meta: LlmMeta | None = None,
) -> ThreadEvaluationResponse:
    cfg = data.scoring
    task_units = units(task)
    unit_of = {criterion: unit.unit_id for unit in task_units for criterion in unit.criterion_ids}
    weights = {unit.unit_id: to_fraction(unit.weight) for unit in task_units}
    unit_values: dict[str, list[Fraction]] = {unit.unit_id: [] for unit in task_units}
    for item in items:
        unit_values[unit_of[item["id"]]] += cfg.measured_values([item["observed"]])
    score = question_score(cfg, weights, unit_values, basic_levels, zero_reason=zero_reason)
    totals = {unit.unit_id: len(unit.criterion_ids) for unit in task_units}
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
                basis=AnswerBasis.ACTUAL,
                evidence=item["evidence"],
                evidence_flag=item["evidence_flag"],
                reasoning=item["reasoning"],
            )
            for item in items
        ],
        delivery=[],
        scores=thread_scores(cfg, score, unit_values, totals, zero_reason),
        feedback=feedback,
        blind_violations=list(blind_violations),
        warnings=list(warnings),
        llm=meta,
    )
