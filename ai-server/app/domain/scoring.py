"""점수 계산. 비율과 점수는 Fraction으로 다루고 응답 직전에 round_score로 바꾼다."""

import math
from collections.abc import Iterable, Mapping, Sequence
from dataclasses import dataclass
from fractions import Fraction
from typing import Any

from app.enums import AnswerBasis, ObservedLevel

GRADES = ("탁월", "우수", "보통", "미흡", "기준미달")
# 높은 수준부터
OBSERVED_ORDER: tuple[str, ...] = (
    ObservedLevel.FULL,
    ObservedLevel.MOSTLY,
    ObservedLevel.PARTIAL,
    ObservedLevel.NONE,
)
_SUB_LEVELS = {"상", "중", "하", "none"}
_REQUIRED_SCORING_KEYS = (
    "level_score",
    "observed_value",
    "ratio_to_level",
    "sub_level_score",
    "job_weight",
    "basic_weight",
    "score_mode",
    "merge_policy",
    "evidence_policy",
    "situational_cap",
)


def to_fraction(value: int | float) -> Fraction:
    """0.85 같은 JSON 소수를 이진 오차 없이 읽는다."""
    return Fraction(str(value))


def round_score(value: Fraction) -> float:
    """소수 둘째 자리 사사오입. 37.125는 37.13이다(round는 짝수 쪽으로 가서 37.12가 된다)."""
    return math.floor(value * 100 + Fraction(1, 2)) / 100


def _mean(values: Sequence[Fraction]) -> Fraction:
    return sum(values, Fraction(0)) / len(values)


@dataclass(frozen=True)
class ScoreConfig:
    """평가 기준 JSON의 _scoring. 기본값 없이 모든 키를 JSON에서 읽는다.

    score_mode: continuous는 등급 기준점 사이를 선형 보간하고 grade는 등급 점수를 그대로 쓴다.
    merge_policy: 같은 준거의 반복 판정을 합치는 방법(max, mean).
    evidence_policy: downgrade는 근거 없는 높은 판정을 낮추고 flag는 표시만 한다.
    situational_cap: 가정형 답변이 받을 수 있는 가장 높은 관찰 수준.
    """

    level_score: Mapping[str, Fraction]
    observed_value: Mapping[str, int]
    ratio_to_level: tuple[tuple[int, str], ...]
    sub_level_score: Mapping[str, Fraction]
    job_weight: Fraction
    basic_weight: Fraction
    score_mode: str
    merge_policy: str
    evidence_policy: str
    situational_cap: str

    @classmethod
    def from_scoring(cls, scoring: Mapping[str, Any]) -> "ScoreConfig":
        if missing := [key for key in _REQUIRED_SCORING_KEYS if key not in scoring]:
            raise ValueError(f"_scoring 필수 키 누락: {missing}")
        cfg = cls(
            level_score={name: to_fraction(score) for name, score in scoring["level_score"].items()},
            observed_value=dict(scoring["observed_value"]),
            ratio_to_level=tuple((threshold, level) for threshold, level in scoring["ratio_to_level"]),
            sub_level_score={name: to_fraction(score) for name, score in scoring["sub_level_score"].items()},
            job_weight=to_fraction(scoring["job_weight"]),
            basic_weight=to_fraction(scoring["basic_weight"]),
            score_mode=scoring["score_mode"],
            merge_policy=scoring["merge_policy"],
            evidence_policy=scoring["evidence_policy"],
            situational_cap=scoring["situational_cap"],
        )
        cfg._validate()
        return cfg

    def _validate(self) -> None:
        errors = []
        if set(self.level_score) != set(GRADES):
            errors.append(f"level_score 키는 {GRADES}여야 함")
        if set(self.observed_value) != set(OBSERVED_ORDER) or not all(
            isinstance(value, int) for value in self.observed_value.values()
        ):
            errors.append("observed_value는 full/mostly/partial/none 네 키의 정수여야 함")
        else:
            values = [self.observed_value[level] for level in OBSERVED_ORDER]
            if values != sorted(set(values), reverse=True) or values[-1] < 0:
                errors.append("observed_value는 full > mostly > partial > none >= 0이어야 함")
        thresholds = [threshold for threshold, _ in self.ratio_to_level]
        if (
            not thresholds
            or not all(isinstance(threshold, int) for threshold in thresholds)
            or thresholds != sorted(set(thresholds), reverse=True)
            or thresholds[-1] != 0
        ):
            errors.append("ratio_to_level 기준은 내림차순 정수 퍼센트이고 마지막이 0이어야 함")
        if any(level not in self.level_score for _, level in self.ratio_to_level):
            errors.append("ratio_to_level의 등급 이름이 level_score에 없음")
        if set(self.sub_level_score) != _SUB_LEVELS:
            errors.append(f"sub_level_score 키는 {sorted(_SUB_LEVELS)}여야 함")
        if self.job_weight < 0 or self.basic_weight < 0 or self.job_weight + self.basic_weight != 1:
            errors.append("job_weight와 basic_weight는 0 이상이고 합이 1이어야 함")
        if self.score_mode not in ("continuous", "grade"):
            errors.append("score_mode는 continuous 또는 grade")
        if self.merge_policy not in ("max", "mean"):
            errors.append("merge_policy는 max 또는 mean")
        if self.evidence_policy not in ("downgrade", "flag"):
            errors.append("evidence_policy는 downgrade 또는 flag")
        if self.situational_cap not in ("full", "mostly", "partial"):
            errors.append("situational_cap은 full, mostly, partial 중 하나")
        if errors:
            raise ValueError("점수 설정 오류: " + " / ".join(errors))

    def value(self, level: str) -> Fraction:
        if level not in self.observed_value:
            raise ValueError(f"알 수 없는 관찰 수준: {level!r} (제외할 값이면 호출 전에 걸러야 함)")
        return Fraction(self.observed_value[level])

    def measured_values(self, levels: Iterable[str]) -> list[Fraction]:
        """미측정 준거를 뺀 값들."""
        return [self.value(level) for level in levels if level != ObservedLevel.NOT_OBSERVED]

    def merge(self, levels: Sequence[str]) -> Fraction:
        """한 준거에 대한 여러 판정을 합친다."""
        values = [self.value(level) for level in levels]
        return max(values) if self.merge_policy == "max" else _mean(values)

    def exact_ratio(self, values: Sequence[Fraction], top_k: int | None = None) -> Fraction:
        picked = sorted(values, reverse=True)[:top_k] if top_k else list(values)
        if not picked:
            raise ValueError("측정된 준거가 없음")
        return _mean(picked) / self.observed_value["full"]

    def level_of(self, ratio: Fraction) -> str:
        for threshold, level in self.ratio_to_level:
            if ratio * 100 >= threshold:
                return level
        raise ValueError(f"비율은 0 이상이어야 함: {ratio}")

    def points(self, ratio: Fraction) -> Fraction:
        level = self.level_of(ratio)
        if self.score_mode == "grade":
            return self.level_score[level]
        anchors = sorted((Fraction(threshold, 100), self.level_score[name]) for threshold, name in self.ratio_to_level)
        for (x0, y0), (x1, y1) in zip(anchors, anchors[1:], strict=False):
            if x0 <= ratio < x1:
                return y0 + (y1 - y0) * (ratio - x0) / (x1 - x0)
        return anchors[-1][1]

    def basic_average(self, levels: Iterable[str]) -> Fraction | None:
        """하위능력 평균. 측정된 하위능력이 없으면 None이다."""
        usable = []
        for level in levels:
            if level == ObservedLevel.NOT_OBSERVED:
                continue
            if level not in self.sub_level_score:
                raise ValueError(f"알 수 없는 하위능력 수준: {level!r}")
            usable.append(self.sub_level_score[level])
        return _mean(usable) if usable else None

    def combine(self, job: Fraction | None, basic: Fraction | None) -> tuple[Fraction | None, bool]:
        """직무와 전달력을 합친다. 한쪽이 없으면 있는 쪽만 쓰고 partial=True다."""
        if job is not None and basic is not None:
            return job * self.job_weight + basic * self.basic_weight, False
        return (job if job is not None else basic), True


def normalize_weights(weights: Mapping[str, Fraction | None]) -> dict[str, Fraction]:
    """합이 1이 되게 맞춘다. None은 남은 비중을 균등하게 나눠 갖는다."""
    fixed = {unit: weight for unit, weight in weights.items() if weight is not None}
    free = [unit for unit, weight in weights.items() if weight is None]
    if any(weight < 0 for weight in fixed.values()):
        raise ValueError(f"음수 비중: {weights}")
    total = sum(fixed.values(), Fraction(0))
    if total > 1:
        raise ValueError(f"고정 비중 합이 1을 넘음: {total}")
    if free and total == 1:
        raise ValueError(f"고정 비중 합이 1이라 비중 미지정 능력단위 {free}가 0이 됨")
    if not free and total == 0:
        raise ValueError("비중 합이 0")
    if free:
        return {**fixed, **{unit: (1 - total) / len(free) for unit in free}}
    return {unit: weight / total for unit, weight in fixed.items()}


def apply_situational_cap(items: list[dict[str, Any]], cfg: ScoreConfig) -> None:
    """가정형 답변의 관찰 수준을 상한으로 낮춘다. 처음 판정은 original_observed에 남긴다."""
    for item in items:
        observed = item["observed"]
        if item["basis"] != AnswerBasis.HYPOTHETICAL or observed == ObservedLevel.NOT_OBSERVED:
            continue
        if cfg.value(observed) > cfg.value(cfg.situational_cap):
            item["original_observed"] = item.get("original_observed") or observed
            item["observed"] = cfg.situational_cap


@dataclass(frozen=True)
class QuestionScore:
    """스레드(메인 질문 하나) 점수. 측정되지 않은 값은 None이다."""

    status: str
    zero_reason: str | None
    unit_points: Mapping[str, Fraction | None]
    job: Fraction | None
    basic: Fraction | None
    total: Fraction | None
    partial: bool


@dataclass(frozen=True)
class SectionScore:
    """면접 유형 하나의 점수. unit_points에는 값이 있는 능력단위만 담는다."""

    status: str
    unit_points: Mapping[str, Fraction]
    thread_counts: Mapping[str, int]
    job: Fraction | None
    basic: Fraction | None
    total: Fraction | None
    partial: bool
    avg_answer: Fraction | None


DONE = "DONE"
NOT_ASSESSABLE = "NOT_ASSESSABLE"


def _weighted_mean(points: Mapping[str, Fraction], weights: Mapping[str, Fraction]) -> Fraction | None:
    if not points:
        return None
    normalized = normalize_weights({unit: weights[unit] for unit in points})
    return sum((points[unit] * weight for unit, weight in normalized.items()), Fraction(0))


def question_score(
    cfg: ScoreConfig,
    weights: Mapping[str, Fraction],
    unit_values: Mapping[str, Sequence[Fraction]],
    basic_levels: Iterable[str],
    zero_reason: str | None = None,
) -> QuestionScore:
    """unit_values는 목표 능력단위마다 측정된 준거 값이다. 측정된 준거가 없으면 빈 목록을 넣는다."""
    if zero_reason is not None:
        zero = Fraction(0)
        return QuestionScore(DONE, zero_reason, {unit: zero for unit in unit_values}, zero, zero, zero, False)
    unit_points = {
        unit: cfg.points(cfg.exact_ratio(values)) if values else None for unit, values in unit_values.items()
    }
    job = _weighted_mean({unit: points for unit, points in unit_points.items() if points is not None}, weights)
    # 준거가 하나도 측정되지 않았으면 전달력만으로 점수를 만들지 않는다.
    if job is None:
        return QuestionScore(NOT_ASSESSABLE, None, unit_points, None, None, None, False)
    basic = cfg.basic_average(basic_levels)
    total, partial = cfg.combine(job, basic)
    return QuestionScore(DONE, None, unit_points, job, basic, total, partial)


def section_score(
    cfg: ScoreConfig, weights: Mapping[str, Fraction], questions: Sequence[QuestionScore]
) -> SectionScore:
    """능력단위마다 질문 점수를 평균한 뒤 가중 합한다. 0점 스레드는 평균에 넣고 None은 뺀다."""
    by_unit = {
        unit: [points for question in questions if (points := question.unit_points.get(unit)) is not None]
        for unit in weights
    }
    unit_points = {unit: _mean(points) for unit, points in by_unit.items() if points}
    basics = [question.basic for question in questions if question.basic is not None]
    totals = [question.total for question in questions if question.total is not None]
    if not totals:
        return SectionScore(NOT_ASSESSABLE, {}, {}, None, None, None, False, None)
    job = _weighted_mean(unit_points, weights)
    basic = _mean(basics) if basics else None
    total, partial = cfg.combine(job, basic)
    counts = {unit: len(by_unit[unit]) for unit in unit_points}
    return SectionScore(DONE, unit_points, counts, job, basic, total, partial, _mean(totals))
