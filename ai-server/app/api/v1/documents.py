"""본문 추출과 직무기술서의 직무역량·핵심가치 분석 API. 역량은 공통 추출기(CompetencyExtractor)로 뽑는다."""

import asyncio

from fastapi import APIRouter, FastAPI, Request
from pydantic import ValidationError

from app.api.deps import Deps
from app.core.errors import AppError, ErrorCode
from app.enums import CompanyType
from app.schemas.documents import (
    Competency,
    CompetencyExtractionRequest,
    CompetencyExtractionResponse,
    DocumentAnalysisRequest,
    DocumentAnalysisResponse,
    ExtractedCompetency,
    JobDescription,
)
from app.services.document_sources import pdf_text, url_text
from app.services.documents.competency_extractor import CompetencyExtractor

router = APIRouter()
# Spring document_competencies에 저장하는 개수
MAX_JOB_SKILLS = 20
MAX_CORE_VALUES = 10
# 서류 하나만 보내므로 추출기가 인용을 대조할 문서 ID는 하나다.
_DOCUMENT_ID = 1
_MAX_TEXT = 2000


def _competency(item: ExtractedCompetency) -> Competency:
    # Spring은 비지 않은 설명을 받으므로 설명이 없으면 이름을 쓴다.
    return Competency(
        name=item.name, description=(item.description or item.name)[:_MAX_TEXT], evidence=item.source_quote[:_MAX_TEXT]
    )


@router.post("/document-analysis", response_model=DocumentAnalysisResponse)
async def analyze(body: DocumentAnalysisRequest, request: Request) -> DocumentAnalysisResponse:
    try:
        async with asyncio.timeout(90), request.app.state.document_slots:
            if body.source == "FILE":
                text = await asyncio.to_thread(pdf_text, body.pdf_base64 or "")
            elif body.source == "URL":
                text = await asyncio.to_thread(url_text, body.url or "", request.app.state.settings.document_url_hosts)
            else:
                text = (body.text or "").strip()
            if not text:
                raise AppError(ErrorCode.DOCUMENT_TEXT_UNAVAILABLE, "본문이 비어 있어요.")
            competencies: list[Competency] = []
            core_values: list[Competency] = []
            if body.doc_type == "JOB_DESCRIPTION":
                # 역량 추출은 공고 역량 추출 API와 같은 추출기를 쓴다. 인용이 원문에 없는 항목만 빠진다(#108).
                extractor: CompetencyExtractor = request.app.state.competency_extractor
                extracted = await extractor.extract(
                    CompetencyExtractionRequest(
                        request_id=body.request_id,
                        company_type=CompanyType.PRIVATE,
                        documents=[JobDescription(document_id=_DOCUMENT_ID, doc_type="JOB_DESCRIPTION", text=text)],
                        max_job_skills=MAX_JOB_SKILLS,
                        max_core_values=MAX_CORE_VALUES,
                    )
                )
                competencies = [_competency(item) for item in extracted.job_skills]
                core_values = [_competency(item) for item in extracted.core_values]
            return DocumentAnalysisResponse(
                request_id=body.request_id, text=text, competencies=competencies, core_values=core_values
            )
    except ValidationError as exc:
        raise AppError(ErrorCode.LLM_SCHEMA_VIOLATION, "역량 결과 형식이 올바르지 않아요.") from exc
    except TimeoutError as exc:
        raise AppError(ErrorCode.LLM_TIMEOUT, "문서 분석 시간이 초과됐어요.") from exc


def install(app: FastAPI, deps: Deps) -> None:
    app.state.competency_extractor = CompetencyExtractor(
        deps.llm_runner, deps.rubrics, deps.settings.competency_timeout_s
    )


@router.post("/competency-extractions")
async def extract_competencies(body: CompetencyExtractionRequest, request: Request) -> CompetencyExtractionResponse:
    service: CompetencyExtractor = request.app.state.competency_extractor
    return await service.extract(body)
