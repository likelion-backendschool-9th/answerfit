"""경험 면접 꼬리질문 정책. LLM·IO 없는 순수 함수만 둔다."""

from collections.abc import Collection, Mapping
from dataclasses import dataclass

from app.enums import NextAction, PrecheckResult
from app.rubrics.models import RubricBundle
from app.rubrics.rules import HYPOTHETICAL_PROBE

# experience.json _probe_rules.selection
_UNIT_PRIORITY = ("U2", "U1", "U4", "U3", "U5")


def unit_priority(unit_id: str) -> int:
    """순서표에 없는 능력단위(평가 기준에 새로 생긴 단위)는 맨 뒤에 둔다."""
    return _UNIT_PRIORITY.index(unit_id) if unit_id in _UNIT_PRIORITY else len(_UNIT_PRIORITY)


@dataclass(frozen=True)
class ProbeConfig:
    """templates에는 확정된 문장만 있다. criterion_priority는 먼저 물을 준거 순서다."""

    max_per_main: int
    max_stt_retries: int
    templates: Mapping[str, str]
    criterion_priority: tuple[str, ...]


@dataclass(frozen=True)
class TurnCheck:
    """스레드에서 지금까지 근거가 확인된 준거와 답변의 성격."""

    observed_ids: frozenset[str]
    hypothetical_only: bool


@dataclass(frozen=True)
class Decision:
    """probe_id는 FOLLOW_UP일 때만 있다."""

    action: NextAction
    probe_id: str | None = None


def probe_config(bundle: RubricBundle, max_per_main: int, max_stt_retries: int) -> ProbeConfig:
    units = sorted(bundle.task.job_competencies, key=lambda unit: unit_priority(unit.unit_id))
    return ProbeConfig(
        max_per_main=max_per_main,
        max_stt_retries=max_stt_retries,
        templates=bundle.type_rubric.rules.get("_probe_templates", {}),
        criterion_priority=tuple(criterion_id for unit in units for criterion_id in unit.criterion_ids),
    )


def decide(
    precheck: PrecheckResult,
    check: TurnCheck | None,
    follow_up_count: int,
    stt_retry_count: int,
    asked_probe_ids: Collection[str],
    target_criteria_ids: Collection[str],
    cfg: ProbeConfig,
) -> Decision:
    """check는 precheck가 VALID일 때만 쓴다."""
    if precheck is PrecheckResult.STT_NOISE and stt_retry_count < cfg.max_stt_retries:
        return Decision(NextAction.RETRY_STT)
    if precheck is not PrecheckResult.VALID or check is None or follow_up_count >= cfg.max_per_main:
        return Decision(NextAction.NEXT_MAIN)
    missing = [
        criterion_id
        for criterion_id in cfg.criterion_priority
        if criterion_id in target_criteria_ids and criterion_id not in check.observed_ids
    ]
    probes = [HYPOTHETICAL_PROBE, *missing] if check.hypothetical_only else missing
    for probe_id in probes:
        if probe_id in cfg.templates and probe_id not in asked_probe_ids:
            return Decision(NextAction.FOLLOW_UP, probe_id)
    return Decision(NextAction.NEXT_MAIN)
