"""인성 면접의 메인 질문을 구성한다. LLM을 쓰지 않고 같은 requestId면 같은 결과를 낸다."""

import hashlib
import logging
import random
import re
from collections.abc import Collection, Sequence

from app.core.errors import AppError, ErrorCode
from app.domain.text import norm_for_match
from app.enums import InterviewType
from app.prompts.blocks import env
from app.rubrics.models import RubricBundle, Unit
from app.rubrics.registry import RubricRegistry
from app.schemas.personality import (
    BankCandidate,
    CoreValue,
    PersonalityQuestionSetRequest,
    PersonalityQuestionSetResponse,
    PlanCoverage,
    PlannedQuestion,
)

logger = logging.getLogger(__name__)

# 핵심가치 정합을 보는 능력단위. 은행 질문이 아니라 가치 질문으로만 확인한다.
VALUE_UNIT = "U5"


class QuestionPlanner:
    def __init__(self, rubrics: RubricRegistry) -> None:
        self._rubrics = rubrics

    async def plan(self, request: PersonalityQuestionSetRequest) -> PersonalityQuestionSetResponse:
        bundle = self._rubrics.get(InterviewType.PERSONALITY, request.company_type)
        units = {unit.unit_id: unit for unit in bundle.task.job_competencies}
        bank_units = [unit for unit in units.values() if unit.unit_id != VALUE_UNIT]
        _check_candidates(request.bank_candidates, [unit.unit_id for unit in bank_units])
        values = pick_values(request.core_values, request.question_count, bundle)
        bank = pick_bank(
            request.bank_candidates,
            request.question_count - len(values),
            bank_units,
            request.excluded_bank_question_ids,
            int(hashlib.sha256(str(request.request_id).encode()).hexdigest()[:8], 16),
        )
        template = env.from_string(values_template(bundle))
        questions = [_question(order, units[item.unit_id], item.text, bank=item) for order, item in enumerate(bank, 1)]
        questions += [
            _question(order, units[VALUE_UNIT], template.render(value=value.name), value=value)
            for order, value in enumerate(values, len(bank) + 1)
        ]
        planned = {unit_id for question in questions for unit_id in question.target_unit_ids}
        logger.info("personality_questions requestId=%s bank=%d values=%d", request.request_id, len(bank), len(values))
        return PersonalityQuestionSetResponse(
            request_id=request.request_id,
            questions=questions,
            coverage=PlanCoverage(
                planned_units=[unit_id for unit_id in units if unit_id in planned],
                unmeasurable_units=[] if values else [VALUE_UNIT],
            ),
        )


def pick_values(values: Sequence[CoreValue], question_count: int, bundle: RubricBundle) -> list[CoreValue]:
    """질문 수에 따라 앞에서부터 고른다. 이름이 같은 값은 한 번만 쓴다."""
    rule = bundle.type_rubric.rules["_question_rules"]["values_question_count"]
    limit = 1 if question_count <= rule["max_total_for_one"] else rule["max"]
    unique: dict[str, CoreValue] = {}
    for value in values:
        unique.setdefault(norm_for_match(value.name).casefold(), value)
    return list(unique.values())[:limit]


def pick_bank(
    candidates: Sequence[BankCandidate],
    count: int,
    units: Sequence[Unit],
    excluded_ids: Collection[int],
    seed: int,
) -> list[BankCandidate]:
    """가중치가 큰 단위부터 한 바퀴에 하나씩 고른다. 안 본 질문을 먼저 다 쓰고, 모자란 만큼만 본 질문에서 채운다."""
    if len(candidates) < count:
        raise AppError(
            ErrorCode.QUESTION_GENERATION_FAILED, f"인성 문제은행 질문이 부족하다({len(candidates)}/{count})"
        )
    unseen = [item for item in candidates if item.bank_question_id not in excluded_ids]
    seen = [item for item in candidates if item.bank_question_id in excluded_ids]
    picked = _round_robin(unseen, min(count, len(unseen)), units, seed)
    return picked + _round_robin(seen, count - len(picked), units, seed)


def _round_robin(pool: Sequence[BankCandidate], count: int, units: Sequence[Unit], seed: int) -> list[BankCandidate]:
    rng = random.Random(seed)
    queues = []
    for unit in sorted(units, key=lambda unit: (-unit.weight, unit.unit_id)):
        # 요청 순서가 달라도 같은 결과가 나오게 정렬한 뒤 섞는다.
        queue = sorted((item for item in pool if item.unit_id == unit.unit_id), key=lambda item: item.bank_question_id)
        rng.shuffle(queue)
        queues.append(queue)
    picked: list[BankCandidate] = []
    while len(picked) < count:
        picked += [queue.pop() for queue in queues if queue]
    return picked[:count]


def values_template(bundle: RubricBundle) -> str:
    """_question_rules.values_question의 작은따옴표 안이 질문 문장이다."""
    match = re.search(r"'([^']*\{\{ value \}\}[^']*)'", bundle.type_rubric.rules["_question_rules"]["values_question"])
    # 시작할 때 check_rules가 확인한다.
    assert match is not None
    return match.group(1)


def _check_candidates(candidates: Sequence[BankCandidate], unit_ids: Collection[str]) -> None:
    ids = [item.bank_question_id for item in candidates]
    if len(set(ids)) != len(ids):
        raise AppError(ErrorCode.INVALID_INPUT, "bankQuestionId가 중복되었다")
    if not {item.unit_id for item in candidates} <= set(unit_ids):
        raise AppError(ErrorCode.INVALID_INPUT, "은행 질문에 쓸 수 없는 능력단위다")


def _question(
    order: int, unit: Unit, text: str, *, bank: BankCandidate | None = None, value: CoreValue | None = None
) -> PlannedQuestion:
    return PlannedQuestion(
        order=order,
        source="BANK" if bank is not None else "GENERATED",
        bank_question_id=bank.bank_question_id if bank is not None else None,
        core_value_id=value.core_value_id if value is not None else None,
        text=text,
        hint=bank.hint if bank is not None else None,
        target_unit_ids=[unit.unit_id],
        target_criteria_ids=list(unit.criterion_ids),
        intent=f"{unit.unit}: {unit.definition}",
    )
