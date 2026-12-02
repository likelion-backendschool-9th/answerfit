from dataclasses import replace

import pytest

from app.domain.blind import BLIND_PATTERNS
from app.enums import ClaimType, CompanyType, InterviewType
from app.rubrics.loader import load_bundles
from app.services.experience.question_validator import (
    Candidate,
    QuestionLimits,
    RejectReason,
    conflict,
    drop_jd_criterion,
    reject_reason,
    select,
)

BUNDLE = load_bundles()[InterviewType.EXPERIENCE, CompanyType.PRIVATE]
UNIT_CRITERIA = {unit.unit_id: unit.criterion_ids for unit in BUNDLE.task.job_competencies}
LIMITS = QuestionLimits(15000, 150, 10, 0.6, 2, 2, 2)
QUOTE = "주문 조회 API 응답 시간을 줄였습니다"
SOURCES = {11: f"저는 {QUOTE}.", 13: "포트폴리오에만 있는 긴 문장입니다"}
# 서로 2-gram이 거의 겹치지 않는 문장
TEXTS = [
    "느려진 원인을 어떻게 찾으셨나요?",
    "배포 자동화를 시작한 계기를 들려주세요.",
    "동료와 의견이 달랐던 순간을 설명해 주세요.",
    "테스트 범위를 정한 기준이 궁금합니다.",
    "장애 알림을 설계한 과정을 말씀해 주십시오.",
    "문서화에서 맡은 역할은 무엇이었습니까?",
]


def make(index: int = 0, unit: str = "U1", **change) -> Candidate:
    base = Candidate(
        text=TEXTS[index],
        target_unit_ids=(unit,),
        target_criteria_ids=(f"{unit}-C1",),
        competency_id=None,
        source_document_id=11,
        source_quote=QUOTE,
        experience_ref=f"경험{index}",
        claim_type=ClaimType.TECHNICAL,
        tech_keywords=(),
        intent="의도",
        hint="힌트",
    )
    return replace(base, **change)


def reason(candidate: Candidate) -> RejectReason | None:
    return reject_reason(candidate, UNIT_CRITERIA, SOURCES, BUNDLE.profile.blind_items, LIMITS)


@pytest.mark.parametrize(
    ("change", "expected"),
    [
        ({}, None),
        ({"target_unit_ids": ("U1", "U2"), "target_criteria_ids": ("U1-C1", "U2-C1")}, None),
        ({"text": " ?"}, RejectReason.EMPTY_TEXT),
        ({"target_unit_ids": ()}, RejectReason.BAD_UNITS),
        ({"target_unit_ids": ("U1", "U2", "U3")}, RejectReason.BAD_UNITS),
        ({"target_unit_ids": ("U9",)}, RejectReason.BAD_UNITS),
        ({"target_criteria_ids": ()}, RejectReason.BAD_CRITERIA),
        ({"target_criteria_ids": ("U1-C1", "U2-C1")}, RejectReason.BAD_CRITERIA),
        ({"target_unit_ids": ("U2", "U1")}, RejectReason.BAD_CRITERIA),
        ({"source_quote": SOURCES[13]}, RejectReason.QUOTE_NOT_FOUND),
        ({"source_document_id": None}, RejectReason.QUOTE_NOT_FOUND),
        ({"source_quote": "주문 조회 API"}, RejectReason.QUOTE_NOT_FOUND),
        ({"source_quote": "주문조회 API 응답시"}, None),
        ({"text": "가" * 150}, None),
        ({"text": "가" * 151}, RejectReason.TOO_LONG),
    ],
)
def test_reject_reason(change: dict, expected: RejectReason | None) -> None:
    assert reason(make(**change)) == expected


def test_quote_length_boundary() -> None:
    assert reason(make(source_quote="응답 시간을 줄였습니")) is RejectReason.QUOTE_NOT_FOUND
    assert reason(make(source_quote="응답 시간을 줄였습니다")) is None


def test_every_profile_blind_item_has_a_pattern() -> None:
    assert set(BUNDLE.profile.blind_items) <= set(BLIND_PATTERNS)


@pytest.mark.parametrize(
    "text",
    [
        "키와 체중을 알려 주세요.",
        "고향은 어디인가요?",
        "결혼은 하셨나요?",
        "본인 재산을 말씀해 주세요.",
        "부모님은 어떤 일을 하시나요?",
        "부모님 직업을 말씀해 주세요.",
        "어느 대학에서 하신 프로젝트인가요?",
        "학점은 얼마였나요?",
        "나이가 어떻게 되시나요?",
        "성별이 무엇인가요?",
        "종교가 있으신가요?",
        "건강은 괜찮으신가요?",
    ],
)
def test_blind_questions_are_rejected(text: str) -> None:
    assert reason(make(text=text)) is RejectReason.BLIND_ITEM


@pytest.mark.parametrize(
    "text",
    [
        "건강 관리 앱에서 캐시 키는 어떻게 정하셨나요?",
        "나이브 베이즈를 고른 이유가 무엇인가요?",
        "가족 일정 공유 서비스의 동시성 문제를 어떻게 푸셨나요?",
        "학점 계산기의 응답 시간을 어떻게 줄이셨나요?",
        "학교 축제 예매 서버에서 겪은 장애를 말씀해 주세요.",
        "성별 필터 API를 어떻게 설계하셨나요?",
        "그때 느려진 원인은 무엇인가요?",
        "개선 전후의 차이를 어떻게 확인하셨나요?",
    ],
)
def test_experience_topics_are_not_rejected(text: str) -> None:
    assert reason(make(text=text)) is None


@pytest.mark.parametrize("text", ["트랜잭션이란 무엇인가요?", "프로세스와 스레드의 차이를 설명해 주세요."])
def test_knowledge_questions_are_rejected(text: str) -> None:
    assert reason(make(text=text)) is RejectReason.FORBIDDEN_FORM


def test_jd_criterion_is_dropped() -> None:
    kept = drop_jd_criterion(make(target_criteria_ids=("U1-C1", "U1-C4")))
    assert kept.target_criteria_ids == ("U1-C1",)
    assert reason(kept) is None
    assert reason(drop_jd_criterion(make(target_criteria_ids=("U1-C4",)))) is RejectReason.BAD_CRITERIA


def test_conflicts() -> None:
    first = make(0, experience_ref="주문 API", tech_keywords=("Redis", ""))
    assert conflict(make(1, tech_keywords=("",)), [first], LIMITS) is None
    assert conflict(make(1, tech_keywords=("redis",)), [first], LIMITS) is RejectReason.KEYWORD_OVERLAP
    assert conflict(make(1, text=TEXTS[0] + " "), [first], LIMITS) is RejectReason.DUPLICATE
    second = make(1, experience_ref="주문API")
    assert conflict(make(2, experience_ref="주문 api"), [first], LIMITS) is None
    assert conflict(make(2, experience_ref="주문 api"), [first, second], LIMITS) is RejectReason.EXPERIENCE_LIMIT


def test_duplicate_jaccard_boundary() -> None:
    # "가나다라마"(2-gram 4개)와 "가나다라바"는 3/5 = 0.6이다.
    assert conflict(make(text="가나다라마"), [make(1, text="가나다라바")], LIMITS) is RejectReason.DUPLICATE
    assert conflict(make(text="가나다라"), [make(1, text="가나다마")], LIMITS) is None


def test_third_question_on_same_experience_is_skipped() -> None:
    passed = [make(0, "U2", experience_ref="A"), make(1, experience_ref="A"), make(2, experience_ref="A"), make(3)]
    assert select(passed, 3, [], LIMITS) == [passed[0], passed[1], passed[3]]


def test_unused_competencies_come_first_and_llm_order_is_kept() -> None:
    passed = [
        make(0, "U2", competency_id=31),
        make(1, competency_id=31),
        make(2),
        make(3, competency_id=32),
        make(4, competency_id=33),
    ]
    assert select(passed, 3, [], LIMITS) == [passed[0], passed[3], passed[4]]
    assert select(passed, 4, [], LIMITS) == [passed[0], passed[1], passed[3], passed[4]]


def test_last_u2_candidate_replaces() -> None:
    passed = [make(0), make(1), make(2), make(3, "U2")]
    assert select(passed, 3, [], LIMITS) == [passed[0], passed[1], passed[3]]


def test_u2_is_kept_even_if_it_conflicts_with_earlier_candidates() -> None:
    passed = [make(0, tech_keywords=("Redis",)), make(1), make(2), make(3, "U2", tech_keywords=("Redis",))]
    assert select(passed, 3, [], LIMITS) == [passed[1], passed[2], passed[3]]


def test_slot_is_left_open_without_u2() -> None:
    passed = [make(0), make(1), make(2), make(3)]
    assert select(passed, 3, [], LIMITS) == passed[:2]
    assert select(passed[2:], 3, passed[:2], LIMITS) == []
    assert select([make(4, "U2")], 3, passed[:2], LIMITS) == [make(4, "U2")]


def test_secondary_u2_does_not_count() -> None:
    both = make(0, target_unit_ids=("U1", "U2"), target_criteria_ids=("U1-C1", "U2-C1"))
    assert select([both, make(1), make(2)], 3, [], LIMITS) == [both, make(1)]
