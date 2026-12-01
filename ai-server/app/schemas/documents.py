"""서류 분석 계약. 원본은 Spring이 소유권을 확인한 뒤 전달한다."""

from typing import Literal

from pydantic import Field, model_validator

from app.schemas.base import CamelModel, RequestIdModel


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
