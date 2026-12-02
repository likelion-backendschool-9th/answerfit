from dataclasses import replace
from fractions import Fraction as F

import pytest

from app.enums import AnswerBranch, CompanyType, FollowUpType, InterviewType, NextAction, PrecheckResult
from app.rubrics.loader import load_bundles
from app.services.cs.followup_policy import (
    TARGET_CRITERIA,
    Decision,
    decide,
    draft_problem,
    follow_up_branch,
    follow_up_config,
    main_branch,
)
from app.services.cs.keyword_scoring import (
    KEYWORD_UNIT,
    keyword_ids,
    match_keywords,
    mentions_any,
    observed_from_ratio,
    unspoken,
)
from app.services.cs.similarity import cosine

BUNDLE = load_bundles()[InterviewType.CS, CompanyType.PRIVATE]
CFG = follow_up_config(BUNDLE, 1)
TABLE = BUNDLE.type_rubric.rules["_keyword_scoring"]["ratio_to_observed"]
NEXT_MAIN = Decision(NextAction.NEXT_MAIN)
DEEPEN = Decision(NextAction.FOLLOW_UP, FollowUpType.DEEPEN)
SUPPLEMENT = Decision(NextAction.FOLLOW_UP, FollowUpType.SUPPLEMENT)


def test_config_comes_from_rubric() -> None:
    assert (CFG.max_depth, CFG.correct_keyword_ratio, CFG.similarity_threshold) == (2, 70, None)
    criteria = {item for unit in BUNDLE.task.job_competencies for item in unit.criterion_ids}
    assert all(set(ids) <= criteria for ids in TARGET_CRITERIA.values())
    assert KEYWORD_UNIT in BUNDLE.task.weights


@pytest.mark.parametrize(
    ("ratio", "level"),
    [
        (F(100), "full"),
        (F(90), "full"),
        (F(8999, 100), "mostly"),
        (F(60), "mostly"),
        (F(5999, 100), "partial"),
        (F(30), "partial"),
        (F(2999, 100), "none"),
        (F(0), "none"),
    ],
)
def test_keyword_ratio_boundaries(ratio: F, level: str) -> None:
    assert observed_from_ratio(ratio, TABLE) == level


def test_keyword_needs_evidence_in_answer() -> None:
    keywords = keyword_ids(["B+Tree", "정렬", "O(log N)"])
    checked = {
        "K1": {"evidence": "B+Tree로", "matched": True},
        "K2": {"evidence": "순서대로 저장", "matched": True},
        "K3": {"evidence": "", "matched": False},
    }
    match = match_keywords(keywords, checked, "인덱스는 B+Tree로 되어 있습니다", {})
    assert (match.matched, match.missing, match.ratio) == (("B+Tree",), ("정렬", "O(log N)"), F(100, 3))


@pytest.mark.parametrize("evidence", ["뮤택스를", "뮤텍스를"])
def test_misrecognized_term_counts_as_keyword(evidence: str) -> None:
    checked = {"K1": {"evidence": evidence, "matched": True}}
    match = match_keywords({"K1": "뮤텍스"}, checked, "뮤텍스를 씁니다", {"뮤택스": "뮤텍스"})
    assert match.matched == ("뮤텍스",)


def test_mentions_ignores_case_and_spaces() -> None:
    assert mentions_any("o(LOG n)으로 찾는 이유는?", ["O(log N)"])
    assert not mentions_any("탐색이 빠른 이유는?", ["O(log N)", "-"])
    assert unspoken(["정렬", "카디널리티"], ["정렬된 구조입니다"]) == ("카디널리티",)


@pytest.mark.parametrize(
    ("accuracy", "ratio", "expected"),
    [
        ("full", F(100), "CORRECT"),
        ("mostly", F(70), "CORRECT"),
        ("mostly", F(69), "PARTIAL"),
        ("partial", F(100), "PARTIAL"),
        ("not_observed", F(100), "PARTIAL"),
        ("none", F(100), "WRONG"),
    ],
)
def test_main_branch(accuracy: str, ratio: F, expected: str) -> None:
    assert main_branch({"U1-C1": accuracy}, ratio, None, CFG) == AnswerBranch(expected)


def test_similarity_is_ignored_without_threshold() -> None:
    observed = {"U1-C1": "full"}
    assert main_branch(observed, F(100), 0.0, CFG) is AnswerBranch.CORRECT
    strict = replace(CFG, similarity_threshold=0.8)
    assert main_branch(observed, F(100), 0.8, strict) is AnswerBranch.CORRECT
    assert main_branch(observed, F(100), 0.79, strict) is AnswerBranch.PARTIAL
    assert main_branch(observed, F(100), None, strict) is AnswerBranch.CORRECT


@pytest.mark.parametrize(
    ("accuracy", "application", "expected"),
    [
        ("full", "not_observed", "CORRECT"),
        ("mostly", "partial", "CORRECT"),
        ("not_observed", "mostly", "CORRECT"),
        ("not_observed", "partial", "PARTIAL"),
        ("partial", "full", "PARTIAL"),
        ("none", "full", "WRONG"),
        ("not_observed", "none", "WRONG"),
        ("full", "none", "WRONG"),
    ],
)
def test_follow_up_branch(accuracy: str, application: str, expected: str) -> None:
    assert follow_up_branch({"U1-C1": accuracy, "U4-C1": application}) == AnswerBranch(expected)


@pytest.mark.parametrize(
    ("branch", "count", "supplement_used", "expected"),
    [
        (AnswerBranch.CORRECT, 0, False, DEEPEN),
        (AnswerBranch.CORRECT, 1, True, DEEPEN),
        (AnswerBranch.CORRECT, 2, False, NEXT_MAIN),
        (AnswerBranch.PARTIAL, 0, False, SUPPLEMENT),
        (AnswerBranch.PARTIAL, 1, False, SUPPLEMENT),
        (AnswerBranch.PARTIAL, 1, True, NEXT_MAIN),
        (AnswerBranch.PARTIAL, 2, False, NEXT_MAIN),
        (AnswerBranch.WRONG, 0, False, NEXT_MAIN),
    ],
)
def test_decide(branch: AnswerBranch, count: int, supplement_used: bool, expected: Decision) -> None:
    assert decide(PrecheckResult.VALID, branch, count, supplement_used, 0, CFG) == expected


@pytest.mark.parametrize(
    ("precheck", "retries", "expected"),
    [
        (PrecheckResult.STT_NOISE, 0, Decision(NextAction.RETRY_STT)),
        (PrecheckResult.STT_NOISE, 1, NEXT_MAIN),
        (PrecheckResult.EVASIVE, 0, NEXT_MAIN),
        (PrecheckResult.OFF_TOPIC, 0, NEXT_MAIN),
    ],
)
def test_decide_without_judgment(precheck: PrecheckResult, retries: int, expected: Decision) -> None:
    assert decide(precheck, None, 0, False, retries, CFG) == expected


@pytest.mark.parametrize(
    ("follow_up_type", "text", "expected"),
    [
        (FollowUpType.SUPPLEMENT, "탐색 비용은 어떻게 달라지나요?", None),
        (FollowUpType.SUPPLEMENT, "카디널리티가 낮으면 어떻게 되나요?", "KEYWORD_LEAK"),
        (FollowUpType.DEEPEN, "카디널리티가 낮으면 어떻게 되나요?", None),
        (FollowUpType.DEEPEN, " ?", "EMPTY"),
        (FollowUpType.DEEPEN, "가" * 100, None),
        (FollowUpType.DEEPEN, "가" * 101, "TOO_LONG"),
        (FollowUpType.DEEPEN, "나이가 어떻게 되시나요?", "BLIND_ITEM"),
    ],
)
def test_draft_problem(follow_up_type: FollowUpType, text: str, expected: str | None) -> None:
    assert draft_problem(follow_up_type, text, ["카디널리티"], BUNDLE.profile.blind_items, 100) == expected


def test_cosine() -> None:
    assert cosine([1, 0], [2, 0]) == pytest.approx(1)
    assert cosine([1, 0], [0, 1]) == pytest.approx(0)
    assert cosine([1, 0], [1, 0, 0]) is None
    assert cosine([0, 0], [1, 0]) is None
