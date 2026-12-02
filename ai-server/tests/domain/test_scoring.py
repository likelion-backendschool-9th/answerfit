from dataclasses import replace
from fractions import Fraction
from typing import Any

import pytest

from app.domain.scoring import (
    DONE,
    NOT_ASSESSABLE,
    QuestionScore,
    ScoreConfig,
    apply_situational_cap,
    normalize_weights,
    question_score,
    round_score,
    section_score,
)
from app.enums import CompanyType, InterviewType
from app.rubrics.loader import load_bundles

BUNDLE = load_bundles()[InterviewType.EXPERIENCE, CompanyType.PRIVATE]
CFG = BUNDLE.scoring
WEIGHTS = BUNDLE.task.weights
SCORING = BUNDLE.common.scoring
F = Fraction


def question(units: dict[str, list[str]], basic: list[str], zero_reason: str | None = None) -> QuestionScore:
    values = {unit: CFG.measured_values(levels) for unit, levels in units.items()}
    return question_score(CFG, WEIGHTS, values, basic, zero_reason)


@pytest.mark.parametrize(
    ("ratio", "level", "points"),
    [
        (F(1), "탁월", F(100)),
        (F(85, 100), "탁월", F(100)),
        (F(8499, 10000), "우수", F(85) + F(15) * F(1499, 1500)),
        (F(70, 100), "우수", F(85)),
        (F(6999, 10000), "보통", F(70) + F(15) * F(1499, 1500)),
        (F(55, 100), "보통", F(70)),
        (F(5499, 10000), "미흡", F(55) + F(15) * F(1999, 2000)),
        (F(35, 100), "미흡", F(55)),
        (F(3499, 10000), "기준미달", F(40) + F(15) * F(3499, 3500)),
        (F(0), "기준미달", F(40)),
    ],
)
def test_grade_and_continuous_points(ratio: Fraction, level: str, points: Fraction) -> None:
    assert (CFG.level_of(ratio), CFG.points(ratio)) == (level, points)


def test_grade_mode_uses_grade_score() -> None:
    assert replace(CFG, score_mode="grade").points(F(8499, 10000)) == 85


def test_seven_of_ten_is_exactly_on_the_boundary() -> None:
    assert CFG.exact_ratio(CFG.measured_values(["mostly"] * 3)) == F(7, 10)
    assert CFG.points(F(7, 10)) == 85


def test_exact_ratio_needs_values_and_supports_top_k() -> None:
    with pytest.raises(ValueError):
        CFG.exact_ratio([])
    assert CFG.exact_ratio([F(0), F(10), F(4)], top_k=2) == F(7, 10)


def test_unknown_levels_are_errors() -> None:
    with pytest.raises(ValueError):
        CFG.value("not_observed")
    with pytest.raises(ValueError):
        CFG.value("not_measured")
    with pytest.raises(ValueError):
        CFG.basic_average(["최상"])


def test_merge_policy() -> None:
    assert CFG.merge(["full", "partial"]) == 7
    assert replace(CFG, merge_policy="max").merge(["full", "partial"]) == 10


def test_basic_average_skips_only_not_observed() -> None:
    assert CFG.basic_average(["상", "하", "not_observed"]) == 75
    assert CFG.basic_average(["none"]) == 40
    assert CFG.basic_average(["not_observed"]) is None


def test_combine() -> None:
    assert CFG.combine(F(100), F(0)) == (F(85), False)
    assert CFG.combine(F(80), None) == (F(80), True)
    assert CFG.combine(None, F(60)) == (F(60), True)


def test_normalize_weights() -> None:
    assert normalize_weights({"U1": F(25, 100), "U2": F(30, 100)}) == {"U1": F(5, 11), "U2": F(6, 11)}
    assert normalize_weights({"U1": F(1, 2), "U2": None, "U3": None}) == {"U1": F(1, 2), "U2": F(1, 4), "U3": F(1, 4)}
    invalid: list[dict[str, Fraction | None]] = [
        {"U1": F(-1)},
        {"U1": F(2)},
        {"U1": F(1), "U2": None},
        {"U1": F(0)},
        {},
    ]
    for weights in invalid:
        with pytest.raises(ValueError):
            normalize_weights(weights)


@pytest.mark.parametrize("value", [(F("37.125"), 37.13), (F("37.1249"), 37.12), (F(0), 0.0), (F("2.675"), 2.68)])
def test_round_score_rounds_half_up(value: tuple[Fraction, float]) -> None:
    assert round_score(value[0]) == value[1]


@pytest.mark.parametrize(
    ("observed", "basis", "expected", "original"),
    [
        ("full", "HYPOTHETICAL", "mostly", "full"),
        ("mostly", "HYPOTHETICAL", "mostly", None),
        ("not_observed", "HYPOTHETICAL", "not_observed", None),
        ("full", "ACTUAL", "full", None),
    ],
)
def test_situational_cap(observed: str, basis: str, expected: str, original: str | None) -> None:
    items: list[dict[str, Any]] = [{"observed": observed, "basis": basis}]
    apply_situational_cap(items, CFG)
    assert (items[0]["observed"], items[0].get("original_observed")) == (expected, original)


def test_situational_cap_keeps_first_original() -> None:
    items = [{"observed": "mostly", "basis": "HYPOTHETICAL", "original_observed": "full"}]
    apply_situational_cap(items, replace(CFG, situational_cap="partial"))
    assert items == [{"observed": "partial", "basis": "HYPOTHETICAL", "original_observed": "full"}]


def test_unmeasured_unit_is_none_and_weights_are_renormalized() -> None:
    score = question({"U1": ["not_observed"], "U2": ["full", "not_observed"]}, ["상"])
    assert score.unit_points == {"U1": None, "U2": 100}
    assert (score.job, score.total, score.status) == (100, 100, DONE)


def test_none_level_counts_but_not_observed_does_not() -> None:
    assert question({"U1": ["none"]}, []).job == 40
    assert question({"U1": ["full", "none"]}, []).job == CFG.points(F(1, 2))
    assert question({"U1": ["full", "not_observed"]}, []).job == 100


def test_job_without_basic_is_partial() -> None:
    score = question({"U1": ["full"]}, ["not_observed"])
    assert (score.basic, score.total, score.partial) == (None, 100, True)


def test_all_not_observed_is_not_assessable_even_with_basic() -> None:
    score = question({"U1": ["not_observed"]}, ["상"])
    assert (score.status, score.basic, score.total) == (NOT_ASSESSABLE, None, None)


def test_zero_rule_overrides_judgments() -> None:
    score = question({"U1": ["full"], "U2": ["full"]}, ["상"], "EVASIVE")
    assert score.unit_points == {"U1": 0, "U2": 0}
    assert (score.basic, score.total, score.zero_reason, score.status) == (0, 0, "EVASIVE", DONE)


def test_section_matches_plan_example_with_evasive_zero() -> None:
    answered = QuestionScore(DONE, None, {"U2": F(75)}, F(75), F(70), F("74.25"), False)
    evasive = question({"U1": []}, [], "EVASIVE")
    unmeasured = question({"U3": []}, [])
    section = section_score(CFG, WEIGHTS, [answered, evasive, unmeasured])
    assert (section.job, section.basic, section.total, section.avg_answer) != (None, None, None, None)
    assert [
        round_score(v) for v in (section.job, section.basic, section.total, section.avg_answer) if v is not None
    ] == [
        40.91,
        35.0,
        40.02,
        37.13,
    ]
    assert section.unit_points == {"U1": 0, "U2": 75}
    assert section.thread_counts == {"U1": 1, "U2": 1}
    assert not section.partial


def test_section_averages_zero_thread_within_one_unit() -> None:
    section = section_score(CFG, WEIGHTS, [question({"U1": ["full"]}, ["상"]), question({"U1": []}, [], "OFF_TOPIC")])
    assert (section.unit_points, section.basic, section.total) == ({"U1": F(50)}, 50, 50)


def test_section_without_any_score_is_not_assessable() -> None:
    for questions in ([], [question({"U1": []}, [])]):
        section = section_score(CFG, WEIGHTS, questions)
        assert (section.status, section.total, section.avg_answer) == (NOT_ASSESSABLE, None, None)


def test_section_without_basic_is_partial() -> None:
    section = section_score(CFG, WEIGHTS, [question({"U1": ["full"]}, [])])
    assert (section.total, section.partial) == (100, True)


@pytest.mark.parametrize("key", [key for key in SCORING if not key.startswith("_")])
def test_every_scoring_key_is_required(key: str) -> None:
    with pytest.raises(ValueError, match=key):
        ScoreConfig.from_scoring({k: v for k, v in SCORING.items() if k != key})


@pytest.mark.parametrize(
    "change",
    [
        {"level_score": {"탁월": 100}},
        {"observed_value": {"full": 10, "mostly": 7, "partial": 4}},
        {"observed_value": {"full": 10, "mostly": 7.5, "partial": 4, "none": 0}},
        {"observed_value": {"full": 7, "mostly": 7, "partial": 4, "none": 0}},
        {"ratio_to_level": []},
        {"ratio_to_level": [[85, "탁월"], [35, "미흡"]]},
        {"ratio_to_level": [[35, "미흡"], [85, "탁월"], [0, "기준미달"]]},
        {"ratio_to_level": [[85, "최고"], [0, "기준미달"]]},
        {"sub_level_score": {"상": 100}},
        {"job_weight": 0.8},
        {"job_weight": 1.2, "basic_weight": -0.2},
        {"score_mode": "x"},
        {"merge_policy": "x"},
        {"evidence_policy": "x"},
        {"situational_cap": "none"},
    ],
)
def test_invalid_scoring_is_rejected(change: dict[str, Any]) -> None:
    with pytest.raises(ValueError):
        ScoreConfig.from_scoring({**SCORING, **change})
