"""경험 질문 후보를 검사하고 고른다. LLM·IO 없는 순수 함수만 둔다."""

import re
from collections.abc import Collection, Mapping, Sequence
from dataclasses import dataclass, replace
from enum import StrEnum

from app.domain.blind import asks_blind_item
from app.domain.evidence import evidence_found
from app.domain.text import norm_for_match
from app.enums import ClaimType

# 문제 해결 질문을 하나 이상 넣는다 (experience.json _question_rules.coverage)
REQUIRED_UNIT = "U2"
# 채용공고가 없으면 미측정이다 (experience.json U1 focus_points)
JD_CRITERION = "U1-C4"


class RejectReason(StrEnum):
    EMPTY_TEXT = "EMPTY_TEXT"
    BAD_UNITS = "BAD_UNITS"
    BAD_CRITERIA = "BAD_CRITERIA"
    QUOTE_NOT_FOUND = "QUOTE_NOT_FOUND"
    TOO_LONG = "TOO_LONG"
    BLIND_ITEM = "BLIND_ITEM"
    FORBIDDEN_FORM = "FORBIDDEN_FORM"
    DUPLICATE = "DUPLICATE"
    EXPERIENCE_LIMIT = "EXPERIENCE_LIMIT"
    KEYWORD_OVERLAP = "KEYWORD_OVERLAP"


@dataclass(frozen=True)
class QuestionLimits:
    """값은 core/settings.py에서 읽는다."""

    document_max_chars: int
    question_max_chars: int
    quote_min_chars: int
    duplicate_jaccard: float
    questions_per_experience: int
    extra_candidates: int
    max_regenerations: int


@dataclass(frozen=True)
class Candidate:
    """source_document_id는 요청에 없는 서류를 가리키면 None이다."""

    text: str
    target_unit_ids: tuple[str, ...]
    target_criteria_ids: tuple[str, ...]
    competency_id: int | None
    source_document_id: int | None
    source_quote: str
    experience_ref: str
    claim_type: ClaimType
    tech_keywords: tuple[str, ...]
    intent: str
    hint: str


# 정의를 묻는 지식 질문. "원인은 무엇인가요"처럼 경험을 묻는 질문은 걸리지 않는다.
_FORBIDDEN_FORM = re.compile(r"(이란|란)\s*(무엇|뭔)|의\s*차이(점)?[은는을를]?\s*(무엇|설명)")


def drop_jd_criterion(candidate: Candidate) -> Candidate:
    criteria = tuple(item for item in candidate.target_criteria_ids if item != JD_CRITERION)
    return replace(candidate, target_criteria_ids=criteria)


def reject_reason(
    candidate: Candidate,
    unit_criteria: Mapping[str, Collection[str]],
    sources: Mapping[int, str],
    blind_items: Collection[str],
    limits: QuestionLimits,
) -> RejectReason | None:
    """문제가 없으면 None. unit_criteria는 능력단위별 준거 ID, sources는 인용할 수 있는 서류 원문이다."""
    units, criteria = candidate.target_unit_ids, candidate.target_criteria_ids
    if not norm_for_match(candidate.text):
        return RejectReason.EMPTY_TEXT
    if not 1 <= len(units) <= 2 or len(set(units)) != len(units) or not set(units) <= set(unit_criteria):
        return RejectReason.BAD_UNITS
    allowed = {item for unit in units for item in unit_criteria[unit]}
    # 준거가 없는 목표 단위는 채점할 수 없다.
    if not set(criteria) <= allowed or any(set(unit_criteria[unit]).isdisjoint(criteria) for unit in units):
        return RejectReason.BAD_CRITERIA
    source = sources.get(candidate.source_document_id) if candidate.source_document_id is not None else None
    quote = candidate.source_quote
    if source is None or len(norm_for_match(quote)) < limits.quote_min_chars or not evidence_found(quote, [source]):
        return RejectReason.QUOTE_NOT_FOUND
    if len(candidate.text) > limits.question_max_chars:
        return RejectReason.TOO_LONG
    if asks_blind_item(candidate.text, blind_items):
        return RejectReason.BLIND_ITEM
    if _FORBIDDEN_FORM.search(candidate.text):
        return RejectReason.FORBIDDEN_FORM
    return None


def conflict(candidate: Candidate, chosen: Sequence[Candidate], limits: QuestionLimits) -> RejectReason | None:
    """이미 고른 질문과 함께 쓸 수 없는 이유. 없으면 None."""
    if any(_jaccard(candidate.text, other.text) >= limits.duplicate_jaccard for other in chosen):
        return RejectReason.DUPLICATE
    same = sum(_key(candidate.experience_ref) == _key(other.experience_ref) for other in chosen)
    if same >= limits.questions_per_experience:
        return RejectReason.EXPERIENCE_LIMIT
    if any(_keywords(candidate) & _keywords(other) for other in chosen):
        return RejectReason.KEYWORD_OVERLAP
    return None


def has_required_unit(chosen: Sequence[Candidate], required: str | None = REQUIRED_UNIT) -> bool:
    """required가 None이면(공기업) 꼭 넣을 능력단위가 없다."""
    return required is None or any(candidate.target_unit_ids[0] == required for candidate in chosen)


def select(
    passed: Sequence[Candidate],
    count: int,
    prior: Sequence[Candidate],
    limits: QuestionLimits,
    required: str | None = REQUIRED_UNIT,
) -> list[Candidate]:
    """prior에 더해 count개가 되도록 새로 고른 질문을 LLM 순서로 돌려준다. 모자랄 수 있다."""
    picked = _fill(passed, count, prior, limits)
    if has_required_unit([*prior, *picked], required):
        return picked
    # U2 후보가 먼저 고른 질문과 겹쳐 밀렸을 수 있어 U2를 먼저 놓고 다시 고른다.
    retries = [
        _fill(passed, count, prior, limits, seed)
        for seed in passed
        if has_required_unit([seed], required) and conflict(seed, prior, limits) is None
    ]
    if retries:
        return max(retries, key=len)
    # U2 후보가 없으면 한 자리를 비워 재생성한다.
    return _fill(passed, count - 1, prior, limits)


def _fill(
    passed: Sequence[Candidate],
    count: int,
    prior: Sequence[Candidate],
    limits: QuestionLimits,
    seed: Candidate | None = None,
) -> list[Candidate]:
    chosen = [seed] if seed else []
    while len(prior) + len(chosen) < count:
        taken = [*prior, *chosen]
        used = {candidate.competency_id for candidate in taken} | {None}
        eligible = [candidate for candidate in passed if conflict(candidate, taken, limits) is None]
        if not eligible:
            break
        # min은 같은 값이면 앞의 것을 고르므로 LLM 순서가 유지된다.
        chosen.append(min(eligible, key=lambda candidate: candidate.competency_id in used))
    return sorted(chosen, key=passed.index)


def _key(text: str) -> str:
    return norm_for_match(text).casefold()


def _keywords(candidate: Candidate) -> set[str]:
    return {key for keyword in candidate.tech_keywords if (key := _key(keyword))}


def _jaccard(left: str, right: str) -> float:
    first, second = _bigrams(left), _bigrams(right)
    return len(first & second) / len(first | second)


def _bigrams(text: str) -> set[str]:
    key = _key(text)
    return {key[index : index + 2] for index in range(max(len(key) - 1, 1))}
