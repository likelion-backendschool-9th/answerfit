"""채용 공고에서 직무역량·핵심가치를 뽑고 인용을 원문과 대조한다."""

import asyncio
import logging
from collections.abc import Mapping, Sequence
from typing import Any

from app.core.errors import AppError, ErrorCode
from app.core.providers import LLMTask
from app.domain.evidence import evidence_found
from app.domain.text import norm_for_match, unescape_data
from app.enums import InterviewType
from app.prompts.documents import competency_prompt, competency_schema
from app.rubrics.registry import RubricRegistry
from app.schemas.documents import (
    CompetencyExtractionRequest,
    CompetencyExtractionResponse,
    CompetencyKind,
    DroppedCompetency,
    DropReason,
    ExtractedCompetency,
)
from app.services.llm_runner import LLMRunner

logger = logging.getLogger(__name__)

# Spring document_competencies.name의 길이
_MAX_NAME_LENGTH = 100


class CompetencyExtractor:
    def __init__(self, runner: LLMRunner, rubrics: RubricRegistry, timeout_s: float) -> None:
        self._runner = runner
        self._rubrics = rubrics
        self._timeout_s = timeout_s

    async def extract(self, request: CompetencyExtractionRequest) -> CompetencyExtractionResponse:
        try:
            async with asyncio.timeout(self._timeout_s):
                return await self._extract(request)
        except TimeoutError as exc:
            logger.warning("competency_timeout requestId=%s", request.request_id)
            raise AppError(ErrorCode.LLM_TIMEOUT, "역량 추출 시간이 초과되었다") from exc

    async def _extract(self, request: CompetencyExtractionRequest) -> CompetencyExtractionResponse:
        bundle = self._rubrics.get(InterviewType.PERSONALITY, request.company_type)
        texts = {document.document_id: document.text for document in request.documents}
        if len(texts) != len(request.documents):
            raise AppError(ErrorCode.INVALID_INPUT, "documentId가 중복되었다")
        if not all(text.strip() for text in texts.values()):
            raise AppError(ErrorCode.DOCUMENT_TEXT_UNAVAILABLE, "텍스트가 없는 서류가 있다")
        prompt = competency_prompt(
            bundle,
            [(document.document_id, document.doc_type, document.text) for document in request.documents],
            request.max_job_skills,
            request.max_core_values,
        )
        result = await self._runner.run(
            LLMTask.COMPETENCY_EXTRACTION, prompt, competency_schema(texts), request_id=str(request.request_id)
        )
        dropped: list[DroppedCompetency] = []
        job_skills = _select(
            result.data["job_skills"], CompetencyKind.JOB_SKILL, texts, request.max_job_skills, dropped
        )
        core_values = _select(
            result.data["core_values"], CompetencyKind.CORE_VALUE, texts, request.max_core_values, dropped
        )
        logger.info(
            "competency_done requestId=%s jobSkills=%d coreValues=%d dropped=%d",
            request.request_id,
            len(job_skills),
            len(core_values),
            len(dropped),
        )
        return CompetencyExtractionResponse(
            request_id=request.request_id,
            job_skills=job_skills,
            core_values=core_values,
            dropped=dropped,
            llm=result.meta,
        )


def _select(
    items: Sequence[Mapping[str, Any]],
    kind: CompetencyKind,
    texts: Mapping[int, str],
    limit: int,
    dropped: list[DroppedCompetency],
) -> list[ExtractedCompetency]:
    """인용이 확인된 항목만 남기고, 이름이 같으면 앞의 것을 쓴다. 버린 항목은 dropped에 더한다."""
    sources = {str(document_id): (document_id, text) for document_id, text in texts.items()}
    selected: dict[str, ExtractedCompetency] = {}
    for item in items:
        name = unescape_data(item["name"]).strip()
        quote = unescape_data(item["source_quote"]).strip()
        key = norm_for_match(name).casefold()
        document_id, text = sources.get(item["source_document_id"], (None, ""))
        if document_id is None or not evidence_found(quote, [text]):
            dropped.append(DroppedCompetency(kind=kind, name=name, reason=DropReason.QUOTE_NOT_FOUND))
        elif not key or len(name) > _MAX_NAME_LENGTH:
            dropped.append(DroppedCompetency(kind=kind, name=name, reason=DropReason.INVALID_NAME))
        elif key not in selected and len(selected) < limit:
            selected[key] = ExtractedCompetency(
                name=name,
                description=unescape_data(item["description"]).strip(),
                source_document_id=document_id,
                source_quote=quote,
                sort_order=len(selected) + 1,
            )
    return list(selected.values())
