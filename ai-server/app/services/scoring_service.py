"""스레드 점수를 응답 형태로 바꾸고 섹션 점수를 계산한다. 가중치는 평가 기준에서만 읽는다."""

import logging
from collections.abc import Mapping, Sequence
from fractions import Fraction

from app.core.errors import AppError, ErrorCode
from app.domain.scoring import DONE, QuestionScore, ScoreConfig, round_score, section_score, to_fraction
from app.enums import CompanyType, InterviewType
from app.rubrics.registry import RubricRegistry
from app.schemas.scoring import (
    Coverage,
    ScoreStatus,
    SectionScoreRequest,
    SectionScoreResponse,
    SectionUnit,
    ThreadScoreInput,
    ThreadScores,
    UnitScore,
    ZeroReason,
)

logger = logging.getLogger(__name__)

_RATIO_DIGITS = 4


class ScoringService:
    def __init__(self, rubrics: RubricRegistry) -> None:
        self._rubrics = rubrics

    async def score_section(self, request: SectionScoreRequest) -> SectionScoreResponse:
        bundle = self._rubrics.get(request.interview_type, request.company_type)
        if request.interview_type is InterviewType.PT and request.rubric_version != bundle.version:
            # 공기업 PT도 기사 견해 발표라 사기업 PT 기준으로 판정된다. 판정한 기준의 버전으로 섹션을 낸다.
            # NCS 과제로 만든 예전 공기업 회차는 공기업 과제 기준 버전이라 위 묶음을 그대로 쓴다.
            opinion = self._rubrics.get(InterviewType.PT, CompanyType.PRIVATE)
            if request.rubric_version == opinion.version:
                bundle = opinion
        if request.rubric_version != bundle.version:
            raise AppError(ErrorCode.INVALID_INPUT, f"평가 기준 버전이 다르다(현재 {bundle.version})")
        weights = bundle.task.weights
        ids = [thread.main_question_id for thread in request.threads]
        if len(set(ids)) != len(ids):
            raise AppError(ErrorCode.INVALID_INPUT, "mainQuestionId가 중복되었다")
        if not {unit.unit_id for thread in request.threads for unit in thread.units} <= set(weights):
            raise AppError(ErrorCode.INVALID_INPUT, "평가 기준에 없는 능력단위다")
        section = section_score(bundle.scoring, weights, [_question_score(thread) for thread in request.threads])
        logger.info(
            "section_done requestId=%s interviewType=%s threads=%d status=%s",
            request.request_id,
            request.interview_type,
            len(ids),
            section.status,
        )
        return SectionScoreResponse(
            request_id=request.request_id,
            status=score_status(section.status),
            section_total=_round(section.total),
            section_job=_round(section.job),
            section_basic=_round(section.basic),
            partial=section.partial,
            avg_answer_score=_round(section.avg_answer),
            units=[
                SectionUnit(unit_id=unit, points=round_score(points), thread_count=section.thread_counts[unit])
                for unit, points in section.unit_points.items()
            ],
            coverage=Coverage(
                measured_units=list(section.unit_points),
                unmeasured_units=[unit for unit in weights if unit not in section.unit_points],
            ),
        )


def score_status(status: str) -> ScoreStatus:
    return "DONE" if status == DONE else "NOT_ASSESSABLE"


def thread_scores(
    cfg: ScoreConfig,
    score: QuestionScore,
    unit_values: Mapping[str, Sequence[Fraction]],
    total_criteria: Mapping[str, int],
    zero_reason: ZeroReason | None,
) -> ThreadScores:
    """점수를 매기지 못한 스레드는 units가 비어 있다."""
    units = []
    for unit, points in score.unit_points.items() if score.status == DONE else ():
        ratio = cfg.exact_ratio(unit_values[unit]) if unit_values[unit] and zero_reason is None else None
        units.append(
            UnitScore(
                unit_id=unit,
                ratio=None if ratio is None else round(float(ratio), _RATIO_DIGITS),
                level=None if ratio is None else cfg.level_of(ratio),
                points=_round(points),
                measured_criteria=0 if zero_reason else len(unit_values[unit]),
                total_criteria=total_criteria[unit],
            )
        )
    return ThreadScores(
        units=units,
        job_score=_round(score.job),
        basic_score=_round(score.basic),
        total_score=_round(score.total),
        partial=score.partial,
        zero_reason=zero_reason,
    )


def _question_score(thread: ThreadScoreInput) -> QuestionScore:
    """섹션 계산에 쓰지 않는 직무 점수는 None으로 둔다."""
    return QuestionScore(
        status=thread.status,
        zero_reason=thread.zero_reason,
        unit_points={unit.unit_id: _fraction(unit.points) for unit in thread.units},
        job=None,
        basic=_fraction(thread.basic_score),
        total=_fraction(thread.total_score),
        partial=False,
    )


def _fraction(value: float | None) -> Fraction | None:
    return None if value is None else to_fraction(value)


def _round(value: Fraction | None) -> float | None:
    return None if value is None else round_score(value)
