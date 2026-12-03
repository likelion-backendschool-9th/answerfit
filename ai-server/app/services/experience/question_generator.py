"""서류에서 경험 면접 메인 질문을 만들고, 검증을 통과한 질문만 돌려준다."""

import asyncio
import logging
from collections import Counter
from collections.abc import Iterable, Mapping, Sequence
from dataclasses import replace
from typing import Any

from app.core.errors import AppError, ErrorCode
from app.core.providers import LLMTask
from app.domain.text import unescape_data
from app.enums import ClaimType, CompanyType, DocType, InterviewType
from app.prompts.experience import question_prompt, question_schema
from app.rubrics.public_experience import load_public_experience, track_bundle
from app.rubrics.registry import RubricRegistry
from app.schemas.base import LlmMeta
from app.schemas.experience import (
    GeneratedQuestion,
    JobSkill,
    QuestionSetRequest,
    QuestionSetResponse,
    RegisteredExperience,
)
from app.services.experience.document_excerpts import DocumentExcerpter
from app.services.experience.question_validator import (
    REQUIRED_UNIT,
    Candidate,
    QuestionLimits,
    RejectReason,
    conflict,
    drop_jd_criterion,
    has_required_unit,
    reject_reason,
    select,
)
from app.services.llm_runner import LLMRunner, total_meta

logger = logging.getLogger(__name__)


class QuestionGenerator:
    def __init__(
        self,
        runner: LLMRunner,
        rubrics: RubricRegistry,
        limits: QuestionLimits,
        timeout_s: float,
        excerpter: DocumentExcerpter,
    ) -> None:
        self._runner = runner
        self._rubrics = rubrics
        self._limits = limits
        self._timeout_s = timeout_s
        self._excerpter = excerpter

    async def generate(self, request: QuestionSetRequest) -> QuestionSetResponse:
        try:
            async with asyncio.timeout(self._timeout_s):
                return await self._generate(request)
        except TimeoutError as exc:
            logger.warning("exp_questions_timeout requestId=%s", request.request_id)
            raise AppError(ErrorCode.LLM_TIMEOUT, "질문 생성 시간이 초과되었다") from exc

    async def _generate(self, request: QuestionSetRequest) -> QuestionSetResponse:
        bundle = self._rubrics.get(InterviewType.EXPERIENCE, request.company_type)
        _require_unique("documentId", [document.document_id for document in request.documents])
        _require_unique("competencyId", [skill.competency_id for skill in request.competencies])
        readable = [document for document in request.documents if document.text.strip()]
        public = request.company_type is CompanyType.PUBLIC
        required = None if public else REQUIRED_UNIT
        if public:
            data = load_public_experience()
            track = data.detect_track(document.text for document in readable)
            bundle = track_bundle(bundle, data, track)
            logger.info("exp_questions_track requestId=%s track=%s", request.request_id, track)
        sources = {
            document.document_id: document.text
            for document in readable
            if document.doc_type is not DocType.JOB_DESCRIPTION
        }
        if not sources:
            raise AppError(ErrorCode.DOCUMENT_TEXT_UNAVAILABLE, "텍스트가 있는 자기소개서나 포트폴리오가 없다")
        has_job_posting = bool(request.competencies) or len(readable) > len(sources)

        competencies = [(skill.competency_id, _skill_text(skill)) for skill in request.competencies]
        experiences = [(item.experience_id, _experience_text(item)) for item in request.experiences]
        # 한도를 넘는 서류는 직무역량과 등록 경험에 가까운 부분만 싣는다(#139).
        queries = [text for _, text in competencies] + [item.title for item in request.experiences]
        excerpts = await self._excerpter.excerpt(
            [document.text for document in readable], queries, str(request.request_id)
        )
        documents = [
            (document.document_id, document.doc_type, excerpt)
            for document, excerpt in zip(readable, excerpts, strict=True)
        ]
        max_chars = self._limits.document_max_chars
        warnings = [
            f"DOCUMENT_EXCERPTED:{document.document_id}" for document in readable if len(document.text) > max_chars
        ]
        schema = question_schema(bundle.task, [skill_id for skill_id, _ in competencies], sources)
        unit_criteria = {unit.unit_id: unit.criterion_ids for unit in bundle.task.job_competencies}

        selected: list[Candidate] = []
        rejected: list[tuple[Candidate, RejectReason]] = []
        metas: list[LlmMeta] = []
        while len(selected) < request.question_count and len(metas) <= self._limits.max_regenerations:
            missing = request.question_count - len(selected)
            prompt = question_prompt(
                bundle,
                documents=documents,
                competencies=competencies,
                experiences=experiences,
                selected=[_selected_text(candidate) for candidate in selected],
                rejected=[(candidate.text, reason) for candidate, reason in rejected],
                # 첫 호출은 탈락에 대비해 더 만들고, 재생성은 부족한 만큼만 만든다.
                candidate_count=missing if metas else missing + self._limits.extra_candidates,
                required_unit=None if has_required_unit(selected, required) else REQUIRED_UNIT,
            )
            result = await self._runner.run(
                LLMTask.EXP_QUESTION_GENERATION, prompt, schema, request_id=str(request.request_id)
            )
            metas.append(result.meta)
            candidates = _parse(result.data["candidates"], sources, [skill_id for skill_id, _ in competencies])
            if public:
                candidates = [_main_unit_only(candidate, unit_criteria) for candidate in candidates]
            elif not has_job_posting:
                candidates = [drop_jd_criterion(candidate) for candidate in candidates]
            passed = []
            for candidate in candidates:
                reason = reject_reason(candidate, unit_criteria, sources, bundle.profile.blind_items, self._limits)
                if reason is None:
                    passed.append(candidate)
                else:
                    rejected.append((candidate, reason))
            picked = select(passed, request.question_count, selected, self._limits, required)
            selected += picked
            for candidate in passed:
                if candidate not in picked and (reason := conflict(candidate, selected, self._limits)) is not None:
                    rejected.append((candidate, reason))

        reasons = Counter(reason.value for _, reason in rejected)
        logger.info(
            "exp_questions requestId=%s attempts=%d selected=%d/%d rejected=%s",
            request.request_id,
            len(metas),
            len(selected),
            request.question_count,
            dict(reasons),
        )
        if len(selected) < request.question_count:
            raise AppError(
                ErrorCode.QUESTION_GENERATION_FAILED, _failure(selected, request.question_count, reasons, required)
            )
        return QuestionSetResponse(
            request_id=request.request_id,
            questions=[_to_question(order, candidate) for order, candidate in enumerate(selected, 1)],
            warnings=warnings,
            attempts=len(metas),
            llm=total_meta(metas),
        )


def _require_unique(name: str, ids: Sequence[int]) -> None:
    if len(set(ids)) != len(ids):
        raise AppError(ErrorCode.INVALID_INPUT, f"{name}가 중복되었다")


def _lines(pairs: Iterable[tuple[str, str | None]]) -> str:
    return "\n".join(f"{label}: {value}" for label, value in pairs if value)


def _skill_text(skill: JobSkill) -> str:
    return _lines([("이름", skill.name), ("설명", skill.description), ("공고 원문", skill.evidence)])


def _experience_text(experience: RegisteredExperience) -> str:
    details = [
        pair
        for detail in experience.details
        for pair in (
            ("키워드", ", ".join(detail.keyword)),
            ("내용", detail.content),
            ("성과", detail.performance),
        )
    ]
    return _lines(
        [
            ("제목", experience.title),
            ("활동 유형", experience.activity_type),
            ("소속", experience.organization_name),
            ("역할", experience.my_position),
            *details,
        ]
    )


def _selected_text(candidate: Candidate) -> str:
    competency = str(candidate.competency_id) if candidate.competency_id is not None else None
    return _lines(
        [
            ("질문", candidate.text),
            ("경험", candidate.experience_ref),
            ("기술 키워드", ", ".join(candidate.tech_keywords)),
            ("직무역량 id", competency),
        ]
    )


def _parse(
    items: Sequence[Mapping[str, Any]], document_ids: Iterable[int], competency_ids: Iterable[int]
) -> list[Candidate]:
    documents = {str(document_id): document_id for document_id in document_ids}
    competencies = {str(competency_id): competency_id for competency_id in competency_ids}
    return [
        Candidate(
            text=unescape_data(item["text"]).strip(),
            target_unit_ids=tuple(dict.fromkeys(item["target_unit_ids"])),
            target_criteria_ids=tuple(dict.fromkeys(item["target_criteria_ids"])),
            competency_id=competencies.get(item["competency_id"]),
            source_document_id=documents.get(item["source_document_id"]),
            source_quote=unescape_data(item["source_quote"]).strip(),
            experience_ref=unescape_data(item["experience_ref"]).strip(),
            claim_type=ClaimType(item["claim_type"]),
            tech_keywords=tuple(unescape_data(keyword) for keyword in item["tech_keywords"]),
            intent=unescape_data(item["intent"]).strip(),
            hint=unescape_data(item["hint"]).strip(),
        )
        for item in items
    ]


def _failure(selected: Sequence[Candidate], count: int, reasons: Mapping[str, int], required: str | None) -> str:
    summary = [f"{reason} {number}" for reason, number in reasons.items()]
    if not has_required_unit(selected, required):
        summary.append(f"{REQUIRED_UNIT} 질문 없음")
    return f"검증을 통과한 질문이 부족하다({len(selected)}/{count}): {', '.join(summary)}"


def _main_unit_only(candidate: Candidate, unit_criteria: Mapping[str, Sequence[str]]) -> Candidate:
    """공기업 판정은 주 질문 하나에 능력단위 하나다. 첫 번째(주 단위)와 그 준거만 남긴다."""
    if not candidate.target_unit_ids:
        return candidate
    main = candidate.target_unit_ids[0]
    allowed = set(unit_criteria.get(main, ()))
    criteria = tuple(item for item in candidate.target_criteria_ids if item in allowed)
    return replace(candidate, target_unit_ids=(main,), target_criteria_ids=criteria)


def _to_question(order: int, candidate: Candidate) -> GeneratedQuestion:
    # reject_reason이 요청에 있는 서류인지 확인한 뒤다.
    assert candidate.source_document_id is not None
    return GeneratedQuestion(
        order=order,
        text=candidate.text,
        target_unit_ids=list(candidate.target_unit_ids),
        target_criteria_ids=list(candidate.target_criteria_ids),
        competency_id=candidate.competency_id,
        source_document_id=candidate.source_document_id,
        source_quote=candidate.source_quote,
        experience_ref=candidate.experience_ref,
        claim_type=candidate.claim_type,
        intent=candidate.intent,
        hint=candidate.hint,
    )
