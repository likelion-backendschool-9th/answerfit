from dataclasses import replace

import pytest

from app.domain.evidence import apply_evidence_check, downgrade_one_step, evidence_found
from app.domain.scoring import OBSERVED_ORDER, apply_situational_cap
from app.enums import CompanyType, InterviewType
from app.rubrics.loader import load_bundles

CFG = load_bundles()[InterviewType.EXPERIENCE, CompanyType.PRIVATE].scoring
ANSWER = "슬로우 쿼리 로그를 보니 N+1이었습니다. 그래서 fetch join으로 바꿨습니다."


@pytest.mark.parametrize(
    ("evidence", "found"),
    [
        ("슬로우 쿼리 로그를 보니", True),
        ("슬로우쿼리 로그를, 보니!", True),
        ("슬로우 쿼리 로그를 보니 … fetch join으로 바꿨습니다", True),
        ("슬로우 쿼리 로그를 보니 ... fetch join으로 바꿨습니다", True),
        ("슬로우 쿼리 로그를 보니 … Redis를 붙였습니다", False),
        ("Redis를 붙였습니다", False),
        ("", False),
        (" … ", False),
        # 짧은 단어만 이어 붙이면 어느 원문에나 맞으므로 받지 않는다.
        ("쿼리 … 바꿨습니다", False),
        ("슬로우 쿼리 로그를 보니 … join", False),
    ],
)
def test_evidence_found(evidence: str, found: bool) -> None:
    assert evidence_found(evidence, [ANSWER]) is found


def test_quote_from_another_document_is_rejected() -> None:
    other = "다른 문서에만 있는 문장입니다."
    assert evidence_found(other, [other])
    assert not evidence_found(other, [ANSWER])


@pytest.mark.parametrize(
    ("observed", "evidence", "expected", "original", "flag"),
    [
        ("full", "", "mostly", "full", "empty"),
        ("full", " … ", "mostly", "full", "empty"),
        ("mostly", "원문에 없는 말", "partial", "mostly", "not_in_source"),
        ("partial", "", "partial", None, None),
        ("none", "", "none", None, None),
        ("not_observed", "", "not_observed", None, None),
        ("full", "N+1이었습니다", "full", None, None),
    ],
)
def test_downgrades_one_step(
    observed: str, evidence: str, expected: str, original: str | None, flag: str | None
) -> None:
    item = {"id": "U1-C1", "observed": observed, "evidence": evidence}
    assert apply_evidence_check([item], [ANSWER], CFG) == (["U1-C1"] if flag else [])
    assert (item["observed"], item["original_observed"], item["evidence_flag"]) == (expected, original, flag)


def test_flag_policy_keeps_level() -> None:
    item = {"id": "U1-C1", "observed": "full", "evidence": ""}
    assert apply_evidence_check([item], [ANSWER], replace(CFG, evidence_policy="flag")) == ["U1-C1"]
    assert (item["observed"], item["evidence_flag"]) == ("full", "empty")


@pytest.mark.parametrize(("level", "expected"), [("상", "중"), ("중", "중"), ("하", "하")])
def test_delivery_level_downgrade(level: str, expected: str) -> None:
    item = {"name": "구조화", "level": level, "evidence": ""}
    flagged = apply_evidence_check([item], [ANSWER], CFG, "level", ("상",), ("상", "중", "하"))
    assert (item["level"], flagged) == (expected, ["구조화"] if level == "상" else [])


def test_evidence_check_then_situational_cap_keeps_llm_judgment() -> None:
    item = {"id": "U1-C1", "observed": "full", "evidence": "", "basis": "HYPOTHETICAL"}
    apply_evidence_check([item], [ANSWER], CFG)
    apply_situational_cap([item], CFG)
    assert (item["observed"], item["original_observed"]) == ("mostly", "full")


def test_lowest_level_stays_and_unknown_level_fails() -> None:
    assert downgrade_one_step("none", OBSERVED_ORDER) == "none"
    with pytest.raises(ValueError):
        downgrade_one_step("not_observed", OBSERVED_ORDER)
