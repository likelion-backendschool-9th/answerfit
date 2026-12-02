"""CS 꼬리질문 정책. LLM·IO 없는 순수 함수만 둔다."""

from collections.abc import Collection, Mapping, Sequence
from dataclasses import dataclass
from fractions import Fraction

from app.domain.blind import asks_blind_item
from app.domain.scoring import to_fraction
from app.domain.text import norm_for_match
from app.enums import AnswerBranch, FollowUpType, NextAction, ObservedLevel, PrecheckResult
from app.rubrics.models import RubricBundle
from app.services.cs.keyword_scoring import mentions_any

ACCURACY = "U1-C1"
APPLICATION = "U4-C1"
TARGET_CRITERIA: Mapping[FollowUpType, tuple[str, ...]] = {
    FollowUpType.DEEPEN: (APPLICATION,),
    FollowUpType.SUPPLEMENT: (ACCURACY, "U3-C2"),
}
_GOOD = (ObservedLevel.FULL, ObservedLevel.MOSTLY)


@dataclass(frozen=True)
class FollowUpConfig:
    """similarity_threshold가 None이면 유사도를 분기에 쓰지 않는다."""

    max_depth: int
    correct_keyword_ratio: Fraction
    similarity_threshold: float | None
    max_stt_retries: int


@dataclass(frozen=True)
class Decision:
    """follow_up_type은 FOLLOW_UP일 때만 있다."""

    action: NextAction
    follow_up_type: FollowUpType | None = None


def follow_up_config(bundle: RubricBundle, max_stt_retries: int) -> FollowUpConfig:
    policy = bundle.type_rubric.rules["_followup_policy"]
    return FollowUpConfig(
        max_depth=policy["max_depth"],
        correct_keyword_ratio=to_fraction(policy["correct_keyword_ratio"]),
        similarity_threshold=policy["similarity_threshold"],
        max_stt_retries=max_stt_retries,
    )


def main_branch(
    observed: Mapping[str, str], keyword_ratio: Fraction, similarity: float | None, cfg: FollowUpConfig
) -> AnswerBranch:
    """유사도를 구하지 못했으면 유사도 조건은 보지 않는다."""
    accuracy = observed[ACCURACY]
    if accuracy == ObservedLevel.NONE:
        return AnswerBranch.WRONG
    is_similar = cfg.similarity_threshold is None or similarity is None or similarity >= cfg.similarity_threshold
    if accuracy in _GOOD and keyword_ratio >= cfg.correct_keyword_ratio and is_similar:
        return AnswerBranch.CORRECT
    return AnswerBranch.PARTIAL


def follow_up_branch(observed: Mapping[str, str]) -> AnswerBranch:
    accuracy, application = observed[ACCURACY], observed[APPLICATION]
    # 개념이 맞아도 실무에 틀리게 적용했으면 정답으로 보지 않는다.
    if ObservedLevel.NONE in (accuracy, application):
        return AnswerBranch.WRONG
    if accuracy in _GOOD or (accuracy == ObservedLevel.NOT_OBSERVED and application in _GOOD):
        return AnswerBranch.CORRECT
    return AnswerBranch.PARTIAL


def decide(
    precheck: PrecheckResult,
    branch: AnswerBranch | None,
    follow_up_count: int,
    supplement_used: bool,
    stt_retry_count: int,
    cfg: FollowUpConfig,
) -> Decision:
    """branch는 precheck가 VALID일 때만 쓴다."""
    if precheck is PrecheckResult.STT_NOISE and stt_retry_count < cfg.max_stt_retries:
        return Decision(NextAction.RETRY_STT)
    if precheck is not PrecheckResult.VALID or follow_up_count >= cfg.max_depth:
        return Decision(NextAction.NEXT_MAIN)
    if branch is AnswerBranch.CORRECT:
        return Decision(NextAction.FOLLOW_UP, FollowUpType.DEEPEN)
    if branch is AnswerBranch.PARTIAL and not supplement_used:
        return Decision(NextAction.FOLLOW_UP, FollowUpType.SUPPLEMENT)
    return Decision(NextAction.NEXT_MAIN)


def draft_problem(
    follow_up_type: FollowUpType,
    text: str,
    missing_keywords: Sequence[str],
    blind_items: Collection[str],
    max_chars: int,
) -> str | None:
    """꼬리질문 초안을 쓸 수 없는 이유. 없으면 None."""
    if not norm_for_match(text):
        return "EMPTY"
    if len(text) > max_chars:
        return "TOO_LONG"
    if asks_blind_item(text, blind_items):
        return "BLIND_ITEM"
    if follow_up_type is FollowUpType.SUPPLEMENT and mentions_any(text, missing_keywords):
        return "KEYWORD_LEAK"
    return None
