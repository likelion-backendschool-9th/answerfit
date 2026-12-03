"""서류 분석 계약. 원본은 Spring이 소유권을 확인한 뒤 전달한다."""

from enum import StrEnum
from typing import Literal

from pydantic import Field, model_validator

from app.enums import CompanyType
from app.schemas.base import CamelModel, LlmMeta, RequestIdModel


class DocumentAnalysisRequest(RequestIdModel):
    source: Literal["FILE", "TEXT", "URL"]
    doc_type: Literal["COVER_LETTER", "JOB_DESCRIPTION", "PORTFOLIO"]
    text: str | None = Field(default=None, max_length=100_000)
    pdf_base64: str | None = Field(default=None, max_length=6_990_508)
    url: str | None = Field(default=None, max_length=1000)

    @model_validator(mode="after")
    def source_present(self) -> "DocumentAnalysisRequest":
        value = {"FILE": self.pdf_base64, "TEXT": self.text, "URL": self.url}[self.source]
        if not value or not value.strip():
            raise ValueError("source missing")
        return self


class Competency(CamelModel):
    name: str = Field(min_length=1, max_length=100)
    description: str = Field(min_length=1, max_length=2000)
    evidence: str = Field(min_length=1, max_length=2000)


class DocumentAnalysisResponse(RequestIdModel):
    text: str = Field(min_length=1, max_length=100_000)
    competencies: list[Competency] = Field(max_length=20)
    core_values: list[Competency] = Field(default=[], max_length=10)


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
