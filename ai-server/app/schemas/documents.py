"""서류에서 직무역량·핵심가치를 뽑는 요청·응답."""

from enum import StrEnum
from typing import Literal

from pydantic import Field

from app.enums import CompanyType
from app.schemas.base import CamelModel, LlmMeta, RequestIdModel


class CompetencyKind(StrEnum):
    JOB_SKILL = "JOB_SKILL"
    CORE_VALUE = "CORE_VALUE"


class DropReason(StrEnum):
    QUOTE_NOT_FOUND = "QUOTE_NOT_FOUND"
    INVALID_NAME = "INVALID_NAME"


class JobDescription(CamelModel):
    """text가 비면 서비스가 DOCUMENT_TEXT_UNAVAILABLE로 알리므로 여기서 막지 않는다."""

    document_id: int
    doc_type: Literal["JOB_DESCRIPTION"]
    text: str


class CompetencyExtractionRequest(RequestIdModel):
    company_type: CompanyType
    documents: list[JobDescription] = Field(min_length=1)
    max_job_skills: int = Field(gt=0)
    max_core_values: int = Field(gt=0)


class ExtractedCompetency(CamelModel):
    name: str
    description: str
    source_document_id: int
    source_quote: str
    sort_order: int


class DroppedCompetency(CamelModel):
    kind: CompetencyKind
    name: str
    reason: DropReason


class CompetencyExtractionResponse(RequestIdModel):
    job_skills: list[ExtractedCompetency]
    core_values: list[ExtractedCompetency]
    dropped: list[DroppedCompetency]
    llm: LlmMeta
