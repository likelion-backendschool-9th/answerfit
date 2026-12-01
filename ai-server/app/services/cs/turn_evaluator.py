"""CS 답변 하나를 판정하고 다음 행동을 추천한다. 이 판정이 곧 채점에 쓰인다."""

import asyncio
import logging
from collections.abc import Mapping, Sequence
from dataclasses import dataclass
from typing import Any

from app.core.errors import AppError
from app.core.providers import LLMTask
from app.domain.evidence import apply_evidence_check
from app.domain.precheck import precheck
from app.domain.schema_builder import object_to_items
from app.domain.scoring import ScoreConfig, round_score
from app.domain.text import normalize_terms, unescape_data
from app.enums import AnswerBranch, FollowUpType, InterviewType, NextAction, PrecheckResult, QuestionKind
from app.prompts.cs import turn_prompt, turn_schema
from app.rubrics.models import RubricBundle, Unit
from app.rubrics.registry import RubricRegistry
from app.schemas.base import LlmMeta
from app.schemas.cs import (
    CsCriterionJudgment,
    CsFollowUp,
    CsJudgment,
    CsTurnEvaluationRequest,
    CsTurnEvaluationResponse,
    KeywordResult,
    Similarity,
)
from app.services.cs.followup_policy import (
    TARGET_CRITERIA,
    FollowUpConfig,
    decide,
    draft_problem,
    follow_up_branch,
    follow_up_config,
    main_branch,
)
from app.services.cs.keyword_scoring import (
    KEYWORD_UNIT,
    KeywordMatch,
    keyword_ids,
    match_keywords,
    observed_from_ratio,
    unspoken,
)
from app.services.cs.similarity import SimilarityService
from app.services.judgment import judge_delivery, require_single_thread
from app.services.llm_runner import LLMRunner

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class _Judged:
    """missing은 보완 질문에서 말하면 안 되는 키워드다."""

    judgment: CsJudgment
    branch: AnswerBranch
    missing: tuple[str, ...]
    drafts: Mapping[str, str]
    similarity: Similarity | None
    warnings: list[str]
    meta: LlmMeta


class CsTurnEvaluator:
    def __init__(
        self,
        runner: LLMRunner,
        rubrics: RubricRegistry,
        similarity: SimilarityService,
        max_stt_retries: int,
        draft_max_chars: int,
    ) -> None:
        self._runner = runner
        self._rubrics = rubrics
        self._similarity = similarity
        self._max_stt_retries = max_stt_retries
        self._draft_max_chars = draft_max_chars

    async def evaluate(self, request: CsTurnEvaluationRequest) -> CsTurnEvaluationResponse:
        bundle = self._rubrics.get(InterviewType.CS, request.company_type)
        require_single_thread(request.main_question.question_id, [*request.previous_turns, request.current_turn])
        cfg = follow_up_config(bundle, self._max_stt_retries)
        turn = request.current_turn
        answer = normalize_terms(turn.answer_text, bundle.stt_glossary)

        result = precheck(answer, turn.kind, bundle.precheck, InterviewType.CS)
        judged = await self._judge(request, bundle, cfg, answer) if result is PrecheckResult.VALID else None
        if judged is not None and judged.judgment.off_topic:
            result = PrecheckResult.OFF_TOPIC
        branch = judged.branch if judged is not None and result is PrecheckResult.VALID else None
        decision = decide(
            result, branch, request.follow_up_count, request.supplement_used, request.stt_retry_count, cfg
        )

        action, follow_up = decision.action, None
        warnings = list(judged.warnings) if judged is not None else []
        if judged is not None and decision.follow_up_type is not None:
            text = judged.drafts[decision.follow_up_type.lower()]
            problem = draft_problem(
                decision.follow_up_type, text, judged.missing, bundle.profile.blind_items, self._draft_max_chars
            )
            if problem is None:
                follow_up = _follow_up(decision.follow_up_type, text, judged.missing)
            else:
                # 지원자가 기다리는 중이라 다시 만들지 않고 다음 질문으로 넘어간다.
                action = NextAction.NEXT_MAIN
                warnings.append(f"FOLLOW_UP_DRAFT_REJECTED:{decision.follow_up_type}:{problem}")
        logger.info(
            "cs_turn requestId=%s questionId=%s precheck=%s branch=%s action=%s warnings=%s",
            request.request_id,
            turn.question_id,
            result,
            branch,
            action,
            warnings,
        )
        return CsTurnEvaluationResponse(
            request_id=request.request_id,
            precheck=result,
            judgment=judged.judgment if judged is not None else None,
            similarity=judged.similarity if judged is not None else None,
            branch=branch,
            recommended_action=action,
            follow_up=follow_up,
            warnings=warnings,
            llm=judged.meta if judged is not None else None,
        )

    async def _judge(
        self, request: CsTurnEvaluationRequest, bundle: RubricBundle, cfg: FollowUpConfig, answer: str
    ) -> _Judged:
        main, is_main = request.main_question, request.current_turn.kind is QuestionKind.MAIN
        needs_drafts = request.follow_up_count < cfg.max_depth
        units = [unit for unit in bundle.task.job_competencies if unit.unit_id != KEYWORD_UNIT]
        criterion_ids = [criterion_id for unit in units for criterion_id in unit.criterion_ids]
        keywords = keyword_ids(main.keywords)
        previous = [normalize_terms(turn.answer_text, bundle.stt_glossary) for turn in request.previous_turns]
        conversation = [
            (turn.kind, turn.text, text)
            for turn, text in zip([*request.previous_turns, request.current_turn], [*previous, answer], strict=True)
        ]
        prompt = turn_prompt(
            bundle,
            units,
            category=main.category,
            question=main.text,
            model_answer=main.model_answer,
            keywords=keywords,
            conversation=conversation,
            needs_drafts=needs_drafts,
        )
        schema = turn_schema(criterion_ids, keywords, is_main=is_main, needs_drafts=needs_drafts)
        comparing = asyncio.create_task(self._compare(request, answer)) if is_main else None
        try:
            run = await self._runner.run(LLMTask.CS_TURN_EVALUATION, prompt, schema, request_id=str(request.request_id))
            similarity, warnings = await comparing if comparing is not None else (None, [])
        finally:
            if comparing is not None:
                comparing.cancel()

        data = run.data
        items = _judge_criteria(data["criteria"], criterion_ids, answer, bundle.scoring)
        observed = {item.criterion_id: item.observed for item in items}
        if is_main:
            match = match_keywords(keywords, data["keyword_check"], answer, bundle.stt_glossary)
            items = _with_keywords(items, match, bundle)
            branch = main_branch(observed, match.ratio, similarity.value if similarity is not None else None, cfg)
            missing = match.missing
            keyword_result = KeywordResult(
                matched=list(match.matched), missing=list(match.missing), ratio=round_score(match.ratio)
            )
        else:
            branch = follow_up_branch(observed)
            # 꼬리 턴은 키워드를 판정하지 않으므로 아직 글자로 나오지 않은 키워드를 빠진 것으로 본다.
            missing = unspoken(main.keywords, [*previous, answer])
            keyword_result = None
        drafts = data["follow_up_drafts"] if needs_drafts else {}
        return _Judged(
            judgment=CsJudgment(
                criteria=items,
                keywords=keyword_result,
                delivery=judge_delivery(data["delivery"], [answer], bundle.scoring) if is_main else [],
                misconceptions=[unescape_data(item) for item in data["misconceptions"]],
                off_topic=data["off_topic"],
            ),
            branch=branch,
            missing=missing,
            drafts={name: unescape_data(text).strip() for name, text in drafts.items()},
            similarity=similarity,
            warnings=warnings,
            meta=run.meta,
        )

    async def _compare(self, request: CsTurnEvaluationRequest, answer: str) -> tuple[Similarity | None, list[str]]:
        """유사도는 참고 값이라 임베딩이 실패해도 판정을 막지 않고 경고로 알린다."""
        main = request.main_question
        try:
            similarity = await self._similarity.compare(answer, main.model_answer, main.model_answer_embedding)
        except AppError as exc:
            logger.warning("cs_similarity_failed requestId=%s code=%s", request.request_id, exc.code)
            similarity = None
        return similarity, [] if similarity is not None else ["SIMILARITY_UNAVAILABLE"]


def _judge_criteria(
    judged: Mapping[str, Mapping[str, Any]], criterion_ids: Sequence[str], answer: str, cfg: ScoreConfig
) -> list[CsCriterionJudgment]:
    """근거가 없거나 현재 답변에 없는 높은 판정을 한 단계 낮춘다."""
    by_id = {item["id"]: item for item in object_to_items(judged)}
    items = [by_id[criterion_id] for criterion_id in criterion_ids]
    for item in items:
        item["evidence"] = unescape_data(item["evidence"]).strip()
        item["llm_observed"] = item["observed"]
    apply_evidence_check(items, [answer], cfg)
    return [
        CsCriterionJudgment(
            criterion_id=item["id"],
            observed=item["observed"],
            original_observed=item["llm_observed"],
            evidence=item["evidence"],
            evidence_flag=item["evidence_flag"],
            reasoning=unescape_data(item["reasoning"]).strip(),
        )
        for item in items
    ]


def _with_keywords(
    items: Sequence[CsCriterionJudgment], match: KeywordMatch, bundle: RubricBundle
) -> list[CsCriterionJudgment]:
    """키워드 비율로 계산한 준거를 평가 기준 순서에 맞춰 넣는다."""
    table = bundle.type_rubric.rules["_keyword_scoring"]["ratio_to_observed"]
    observed = observed_from_ratio(match.ratio, table)
    by_id = {item.criterion_id: item for item in items}

    def unit_items(unit: Unit) -> list[CsCriterionJudgment]:
        if unit.unit_id != KEYWORD_UNIT:
            return [by_id[criterion_id] for criterion_id in unit.criterion_ids]
        return [
            CsCriterionJudgment.model_validate(
                {
                    "criterion_id": criterion_id,
                    "observed": observed,
                    "original_observed": None,
                    "evidence": "",
                    "evidence_flag": None,
                    "reasoning": f"keyword ratio {round_score(match.ratio):g}",
                }
            )
            for criterion_id in unit.criterion_ids
        ]

    return [item for unit in bundle.task.job_competencies for item in unit_items(unit)]


def _follow_up(follow_up_type: FollowUpType, text: str, missing: Sequence[str]) -> CsFollowUp:
    if follow_up_type is FollowUpType.DEEPEN:
        intent = "실무 적용과 선택 기준 확인"
    else:
        intent = f"빠진 개념({', '.join(missing)}) 확인" if missing else "핵심 개념 이해 확인"
    return CsFollowUp(
        type=follow_up_type, text=text, intent=intent, target_criteria_ids=list(TARGET_CRITERIA[follow_up_type])
    )
