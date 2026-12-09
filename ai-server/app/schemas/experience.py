"""경험 면접 요청·응답."""

from pydantic import Field

from app.enums import ClaimType, CompanyType, DocType, FitLevel, NextAction, PrecheckResult
from app.schemas.base import CamelModel, LlmMeta, RequestIdModel
from app.schemas.judgment import EvidenceFlag
from app.schemas.threads import FollowUp, ThreadEvaluationRequest


class SourceDocument(CamelModel):
    """text는 비어 있을 수 있다. 쓸 서류가 하나도 없으면 서비스가 DOCUMENT_TEXT_UNAVAILABLE로 알린다."""

    document_id: int
    doc_type: DocType
    text: str


class JobSkill(CamelModel):
    competency_id: int
    name: str
    description: str | None = None
    evidence: str | None = None


class ExperienceDetail(CamelModel):
    keyword: list[str] = []
    content: str | None = None
    performance: str | None = None


class RegisteredExperience(CamelModel):
    experience_id: int
    title: str
    activity_type: str | None = None
    organization_name: str | None = None
    my_position: str | None = None
    details: list[ExperienceDetail] = []


class QuestionSetRequest(RequestIdModel):
    company_type: CompanyType
    question_count: int = Field(ge=3, le=8)
    documents: list[SourceDocument] = Field(min_length=1)
    competencies: list[JobSkill] = []
    experiences: list[RegisteredExperience] = []


class GeneratedQuestion(CamelModel):
    """competency_id는 직무역량과 이어지지 않는 질문이면 None이다."""

    order: int
    text: str
    target_unit_ids: list[str]
    target_criteria_ids: list[str]
    competency_id: int | None
    source_document_id: int
    source_quote: str
    experience_ref: str
    claim_type: ClaimType
    intent: str
    hint: str


class QuestionSetResponse(RequestIdModel):
    """llm의 토큰 수와 지연 시간은 재생성을 포함한 합이다."""

    questions: list[GeneratedQuestion]
    warnings: list[str]
    attempts: int
    llm: LlmMeta


class Observation(CamelModel):
    criterion_id: str
    observed: bool
    evidence: str
    evidence_flag: EvidenceFlag | None


class TurnCheckResponse(RequestIdModel):
    """사전 검사에 걸리면 LLM을 부르지 않아 observations가 비고 llm이 None이다."""

    precheck: PrecheckResult
    observations: list[Observation]
    missing_criteria_ids: list[str]
    recommended_action: NextAction
    follow_up: FollowUp | None
    llm: LlmMeta | None


class ExperienceThreadRequest(ThreadEvaluationRequest):
    has_job_description: bool


class ExperienceFitRequest(ThreadEvaluationRequest):
    """등록 경험이 있는 회원의 메인 질문 하나. 판정 근거는 답변과 등록 경험 원문뿐이다."""

    experiences: list[RegisteredExperience] = Field(min_length=1)


class ExperienceFitResponse(RequestIdModel):
    """사용 경험을 답변에서 확인하지 못하면 used_experience_id와 fit_level이 None이다."""

    main_question_id: int
    used_experience_id: int | None
    fit_level: FitLevel | None
    recommended_experience_id: int | None
    fit_comment: str
    mismatch_comment: str
    warnings: list[str]
    llm: LlmMeta
