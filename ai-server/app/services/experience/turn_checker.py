"""답변 하나를 점검해 다음 행동을 추천한다. 점수를 만들지 않고 결과를 최종 판정에 쓰지 않는다."""

import logging
from collections.abc import Mapping, Sequence
from typing import Any

from app.core.errors import AppError, ErrorCode
from app.core.providers import LLMTask
from app.domain.evidence import evidence_found
from app.domain.precheck import precheck
from app.domain.text import norm_for_match, normalize_terms, unescape_data
from app.enums import FollowUpType, InterviewType, NextAction, PrecheckResult
from app.prompts.experience import turn_check_prompt, turn_check_schema
from app.rubrics.models import RubricBundle
from app.rubrics.registry import RubricRegistry
from app.rubrics.rules import HYPOTHETICAL_PROBE
from app.schemas.base import LlmMeta
from app.schemas.experience import Observation, TurnCheckResponse
from app.schemas.threads import FollowUp, TurnCheckRequest
from app.services.experience.probe_policy import ProbeConfig, TurnCheck, decide, probe_config
from app.services.judgment import require_single_thread
from app.services.llm_runner import LLMRunner

logger = logging.getLogger(__name__)


class TurnChecker:
    def __init__(self, runner: LLMRunner, rubrics: RubricRegistry, max_probes: int, max_stt_retries: int) -> None:
        self._runner = runner
        self._rubrics = rubrics
        self._max_probes = max_probes
        self._max_stt_retries = max_stt_retries

    async def check(self, request: TurnCheckRequest) -> TurnCheckResponse:
        bundle = self._rubrics.get(InterviewType.EXPERIENCE, request.company_type)
        criteria = _target_criteria(request, bundle)
        turns = [*request.previous_turns, request.current_turn]
        require_single_thread(request.main_question.question_id, turns)
        answers = [normalize_terms(turn.answer_text, bundle.stt_glossary) for turn in turns]

        result = precheck(answers[-1], request.current_turn.kind, bundle.precheck, InterviewType.EXPERIENCE)
        observations: list[Observation] = []
        turn_check: TurnCheck | None = None
        meta: LlmMeta | None = None
        if result is PrecheckResult.VALID:
            conversation = [(turn.kind, turn.text, answer) for turn, answer in zip(turns, answers, strict=True)]
            run = await self._runner.run(
                LLMTask.TURN_CHECK,
                turn_check_prompt(bundle, criteria, conversation),
                turn_check_schema(criteria),
                request_id=str(request.request_id),
            )
            meta = run.meta
            observations = [
                _observe(criterion_id, run.data["criteria"][criterion_id], answers) for criterion_id in criteria
            ]
            turn_check = TurnCheck(
                frozenset(item.criterion_id for item in observations if item.observed), run.data["hypothetical_only"]
            )
            if run.data["off_topic"]:
                result = PrecheckResult.OFF_TOPIC
            elif run.data["no_experience"]:
                result = PrecheckResult.NO_EXPERIENCE

        cfg = probe_config(bundle, self._max_probes, self._max_stt_retries)
        decision = decide(
            result,
            turn_check,
            request.follow_up_count,
            request.stt_retry_count,
            request.asked_probe_ids,
            criteria,
            cfg,
        )
        logger.info(
            "exp_turn requestId=%s questionId=%s precheck=%s action=%s probeId=%s",
            request.request_id,
            request.current_turn.question_id,
            result,
            decision.action,
            decision.probe_id,
        )
        return TurnCheckResponse(
            request_id=request.request_id,
            precheck=result,
            observations=observations,
            missing_criteria_ids=[item.criterion_id for item in observations if not item.observed],
            recommended_action=decision.action,
            follow_up=_follow_up(decision.action, decision.probe_id, cfg),
            llm=meta,
        )


def _target_criteria(request: TurnCheckRequest, bundle: RubricBundle) -> dict[str, str]:
    """목표 준거의 ID와 문장. 목표 단위 밖의 준거가 있으면 잘못된 요청이다."""
    meta = request.main_question.rubric_meta
    texts = {
        criterion.id: criterion.text
        for unit in bundle.task.job_competencies
        if unit.unit_id in meta.target_unit_ids
        for element in unit.elements
        for criterion in element.criteria
    }
    if unknown := set(meta.target_criteria_ids) - set(texts):
        raise AppError(ErrorCode.INVALID_INPUT, f"목표 단위에 없는 준거다: {len(unknown)}개")
    return {criterion_id: texts[criterion_id] for criterion_id in meta.target_criteria_ids}


def _observe(criterion_id: str, item: Mapping[str, Any], answers: Sequence[str]) -> Observation:
    """근거가 없거나 답변에 없으면 관찰되지 않은 것으로 보고 한 번 더 물을 기회를 준다."""
    evidence = unescape_data(item["evidence"]).strip()
    flag = None
    if item["observed"] and not evidence_found(evidence, answers):
        flag = "not_in_source" if norm_for_match(evidence) else "empty"
    return Observation(
        criterion_id=criterion_id,
        observed=item["observed"] and flag is None,
        evidence=evidence,
        evidence_flag=flag,
    )


def _follow_up(action: NextAction, probe_id: str | None, cfg: ProbeConfig) -> FollowUp | None:
    if action is not NextAction.FOLLOW_UP or probe_id is None:
        return None
    return FollowUp(
        type=FollowUpType.PROBE,
        probe_id=probe_id,
        target_criterion_id=None if probe_id == HYPOTHETICAL_PROBE else probe_id,
        text=cfg.templates[probe_id],
    )
