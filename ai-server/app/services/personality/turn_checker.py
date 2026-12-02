"""인성 답변 하나의 STAR 요소를 점검해 다음 행동을 추천한다. 점수를 만들지 않는다."""

import logging
from collections.abc import Mapping, Sequence
from typing import Any

from app.core.providers import LLMTask
from app.domain.evidence import evidence_found
from app.domain.precheck import precheck
from app.domain.text import norm_for_match, normalize_terms, unescape_data
from app.enums import FollowUpType, InterviewType, PrecheckResult
from app.prompts.personality import STAR_ELEMENTS, turn_check_prompt, turn_check_schema
from app.rubrics.registry import RubricRegistry
from app.schemas.base import LlmMeta
from app.schemas.personality import (
    PersonalityTurnCheckRequest,
    PersonalityTurnCheckResponse,
    StarElement,
    StarObservation,
)
from app.schemas.threads import FollowUp
from app.services.judgment import require_single_thread
from app.services.llm_runner import LLMRunner
from app.services.personality.probe_policy import SITUATIONAL_PROBE, Decision, ProbeConfig, decide, probe_config

logger = logging.getLogger(__name__)


class PersonalityTurnChecker:
    def __init__(self, runner: LLMRunner, rubrics: RubricRegistry, max_probes: int, max_stt_retries: int) -> None:
        self._runner = runner
        self._rubrics = rubrics
        self._max_probes = max_probes
        self._max_stt_retries = max_stt_retries

    async def check(self, request: PersonalityTurnCheckRequest) -> PersonalityTurnCheckResponse:
        bundle = self._rubrics.get(InterviewType.PERSONALITY, request.company_type)
        turns = [*request.previous_turns, request.current_turn]
        require_single_thread(request.main_question.question_id, turns)
        answers = [normalize_terms(turn.answer_text, bundle.stt_glossary) for turn in turns]

        result = precheck(answers[-1], request.current_turn.kind, bundle.precheck, InterviewType.PERSONALITY)
        star: list[StarObservation] = []
        meta: LlmMeta | None = None
        if result is PrecheckResult.VALID:
            conversation = [(turn.kind, turn.text, answer) for turn, answer in zip(turns, answers, strict=True)]
            run = await self._runner.run(
                LLMTask.TURN_CHECK,
                turn_check_prompt(bundle, conversation),
                turn_check_schema(),
                request_id=str(request.request_id),
            )
            meta = run.meta
            star = [_observe(element, run.data["star"][element], answers) for element in STAR_ELEMENTS]
            if run.data["off_topic"]:
                result = PrecheckResult.OFF_TOPIC
            # 가정형 질문에 답한 턴은 경험이 없어도 유효한 답이다.
            elif run.data["no_experience"] and not request.situational_mode:
                result = PrecheckResult.NO_EXPERIENCE

        cfg = probe_config(bundle, self._max_probes, self._max_stt_retries)
        decision = decide(
            result,
            {item.element for item in star if item.present},
            request.follow_up_count,
            request.stt_retry_count,
            request.asked_probe_ids,
            request.situational_mode,
            cfg,
        )
        logger.info(
            "personality_turn requestId=%s questionId=%s precheck=%s action=%s probeId=%s",
            request.request_id,
            request.current_turn.question_id,
            result,
            decision.action,
            decision.probe_id,
        )
        return PersonalityTurnCheckResponse(
            request_id=request.request_id,
            precheck=result,
            star=star,
            missing_elements=[item.element for item in star if not item.present],
            recommended_action=decision.action,
            follow_up=_follow_up(decision, cfg),
            llm=meta,
        )


def _observe(element: StarElement, item: Mapping[str, Any], answers: Sequence[str]) -> StarObservation:
    """근거가 없거나 답변에 없으면 드러나지 않은 것으로 본다."""
    evidence = unescape_data(item["evidence"]).strip()
    flag = None
    if item["present"] and not evidence_found(evidence, answers):
        flag = "not_in_source" if norm_for_match(evidence) else "empty"
    return StarObservation(
        element=element, present=item["present"] and flag is None, evidence=evidence, evidence_flag=flag
    )


def _follow_up(decision: Decision, cfg: ProbeConfig) -> FollowUp | None:
    if decision.probe_id is None:
        return None
    is_situational = decision.probe_id == SITUATIONAL_PROBE
    return FollowUp(
        type=FollowUpType.SITUATIONAL if is_situational else FollowUpType.PROBE,
        probe_id=decision.probe_id,
        target_criterion_id=None,
        text=cfg.texts[decision.probe_id],
    )
