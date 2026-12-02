"""스레드 점수와 섹션 점수."""

from typing import Literal, Self

from pydantic import Field, model_validator

from app.enums import CompanyType, InterviewType
from app.schemas.base import CamelModel, RequestIdModel

ScoreStatus = Literal["DONE", "NOT_ASSESSABLE"]
ZeroReason = Literal["EVASIVE", "OFF_TOPIC"]


class UnitScore(CamelModel):
    """측정된 준거가 없거나 0점 규칙에 걸리면 ratio와 level이 None이다."""

    unit_id: str
    ratio: float | None
    level: str | None
    points: float | None
    measured_criteria: int
    total_criteria: int


class ThreadScores(CamelModel):
    units: list[UnitScore]
    job_score: float | None
    basic_score: float | None
    total_score: float | None
    partial: bool
    zero_reason: ZeroReason | None


class ThreadUnitPoints(CamelModel):
    unit_id: str
    points: float | None = Field(ge=0, le=100)


class ThreadScoreInput(CamelModel):
    main_question_id: int
    status: ScoreStatus
    zero_reason: ZeroReason | None
    units: list[ThreadUnitPoints]
    basic_score: float | None = Field(ge=0, le=100)
    total_score: float | None = Field(ge=0, le=100)

    @model_validator(mode="after")
    def check_status(self) -> Self:
        has_points = any(unit.points is not None for unit in self.units)
        is_done = self.status == "DONE"
        if is_done != (self.total_score is not None) or is_done != has_points:
            raise ValueError("status와 점수가 맞지 않음")
        return self


class SectionScoreRequest(RequestIdModel):
    company_type: CompanyType
    interview_type: InterviewType
    rubric_version: str
    threads: list[ThreadScoreInput] = Field(min_length=1)


class SectionUnit(CamelModel):
    unit_id: str
    points: float
    thread_count: int


class Coverage(CamelModel):
    measured_units: list[str]
    unmeasured_units: list[str]


class SectionScoreResponse(RequestIdModel):
    status: ScoreStatus
    section_total: float | None
    section_job: float | None
    section_basic: float | None
    partial: bool
    avg_answer_score: float | None
    units: list[SectionUnit]
    coverage: Coverage
