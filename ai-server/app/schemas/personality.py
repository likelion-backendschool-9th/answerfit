"""인성 면접 요청·응답."""

from typing import Annotated, Literal

from pydantic import Field, StringConstraints

from app.enums import CompanyType, NextAction, PrecheckResult
from app.schemas.base import CamelModel, LlmMeta, RequestIdModel
from app.schemas.judgment import EvidenceFlag
from app.schemas.threads import FollowUp, ThreadEvaluationRequest, TurnCheckRequest

NonBlank = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1)]
StarElement = Literal["S_T", "A", "R", "L"]


class BankCandidate(CamelModel):
    bank_question_id: int
    unit_id: str
    text: NonBlank
    hint: str | None = None


class CoreValue(CamelModel):
    """사용자가 직접 입력한 값이면 core_value_id가 None이다."""

    core_value_id: int | None = None
    name: NonBlank


class PersonalityQuestionSetRequest(RequestIdModel):
    company_type: CompanyType
    question_count: int = Field(ge=3, le=8)
    bank_candidates: list[BankCandidate] = Field(min_length=1)
    core_values: list[CoreValue] = []
    excluded_bank_question_ids: list[int] = []


class PlannedQuestion(CamelModel):
    """BANK면 bank_question_id가 있고, GENERATED면 핵심가치 질문이다(직접 입력한 값은 core_value_id가 None)."""

    order: int
    source: Literal["BANK", "GENERATED"]
    bank_question_id: int | None
    core_value_id: int | None
    text: str
    hint: str | None
    target_unit_ids: list[str]
    target_criteria_ids: list[str]
    intent: str


class PlanCoverage(CamelModel):
    planned_units: list[str]
    unmeasurable_units: list[str]


class PersonalityQuestionSetResponse(RequestIdModel):
    questions: list[PlannedQuestion]
    coverage: PlanCoverage


class PersonalityTurnCheckRequest(TurnCheckRequest):
    """situational_mode는 이 스레드에서 가정형 질문을 이미 냈는지다."""

    situational_mode: bool


class StarObservation(CamelModel):
    element: StarElement
    present: bool
    evidence: str
    evidence_flag: EvidenceFlag | None


class PersonalityTurnCheckResponse(RequestIdModel):
    """사전 검사에 걸리면 LLM을 부르지 않아 star가 비고 llm이 None이다."""

    precheck: PrecheckResult
    star: list[StarObservation]
    missing_elements: list[StarElement]
    recommended_action: NextAction
    follow_up: FollowUp | None
    llm: LlmMeta | None


class PersonalityThreadRequest(ThreadEvaluationRequest):
    """core_values는 면접에 쓴 핵심가치 이름이다. 없으면 가치 정합을 확인하지 않는다."""

    core_values: list[NonBlank] = []
