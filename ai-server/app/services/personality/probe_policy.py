"""인성 면접 꼬리질문 정책. LLM·IO 없는 순수 함수만 둔다."""

import re
from collections.abc import Collection, Mapping
from dataclasses import dataclass

from app.enums import NextAction, PrecheckResult
from app.rubrics.models import RubricBundle

SITUATIONAL_PROBE = "SITUATIONAL"
# personality.json _star_probes._note
_STAR_PRIORITY = ("A", "R", "S_T", "L")


@dataclass(frozen=True)
class ProbeConfig:
    """texts는 꼬리질문 ID별 문장이다."""

    max_per_main: int
    max_stt_retries: int
    texts: Mapping[str, str]


@dataclass(frozen=True)
class Decision:
    """probe_id는 FOLLOW_UP일 때만 있다."""

    action: NextAction
    probe_id: str | None = None


def probe_config(bundle: RubricBundle, max_per_main: int, max_stt_retries: int) -> ProbeConfig:
    probes = bundle.type_rubric.rules["_star_probes"]
    texts = {f"STAR-{element}": probes[element] for element in _STAR_PRIORITY}
    # 문장 끝 괄호는 평가자 메모라 지원자에게 읽어 주지 않는다 (99 C32).
    texts[SITUATIONAL_PROBE] = re.sub(r"\s*\([^)]*\)\s*$", "", probes["no_experience"])
    return ProbeConfig(max_per_main, max_stt_retries, texts)


def decide(
    precheck: PrecheckResult,
    present_elements: Collection[str],
    follow_up_count: int,
    stt_retry_count: int,
    asked_probe_ids: Collection[str],
    situational_mode: bool,
    cfg: ProbeConfig,
) -> Decision:
    """present_elements는 근거가 확인된 STAR 요소다. precheck가 VALID일 때만 쓴다."""
    if precheck is PrecheckResult.STT_NOISE and stt_retry_count < cfg.max_stt_retries:
        return Decision(NextAction.RETRY_STT)
    if precheck not in (PrecheckResult.VALID, PrecheckResult.NO_EXPERIENCE) or follow_up_count >= cfg.max_per_main:
        return Decision(NextAction.NEXT_MAIN)
    # 가정형 답변에 "직접 한 행동" 같은 STAR 질문은 맞지 않는다.
    if situational_mode:
        return Decision(NextAction.NEXT_MAIN)
    if precheck is PrecheckResult.NO_EXPERIENCE:
        return Decision(NextAction.FOLLOW_UP, SITUATIONAL_PROBE)
    for element in _STAR_PRIORITY:
        probe_id = f"STAR-{element}"
        if element not in present_elements and probe_id not in asked_probe_ids:
            return Decision(NextAction.FOLLOW_UP, probe_id)
    return Decision(NextAction.NEXT_MAIN)
