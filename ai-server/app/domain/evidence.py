"""판정 근거가 원문에 있는지 대조하고 없으면 판정을 낮춘다."""

import re
from collections.abc import Sequence
from typing import Any

from app.domain.scoring import OBSERVED_ORDER, ScoreConfig
from app.domain.text import norm_for_match

# 조각을 이어 붙인 인용에서 조각 하나의 최소 길이(공백·문장부호를 뺀 글자 수)
_MIN_FRAGMENT_CHARS = 8


def evidence_found(evidence: str, sources: Sequence[str]) -> bool:
    """' … '로 이어 붙인 모든 조각이 원문에 있는지 본다.

    조각을 이었으면 조각마다 일정 길이를 넘어야 한다. 짧은 단어만 이어 붙인 인용은 어느 원문에나 맞기 때문이다.
    """
    haystack = norm_for_match(" ".join(sources))
    parts = [part for part in map(norm_for_match, re.split(r"…|\.\.\.", evidence)) if part]
    if len(parts) > 1 and any(len(part) < _MIN_FRAGMENT_CHARS for part in parts):
        return False
    return bool(parts) and all(part in haystack for part in parts)


def downgrade_one_step(level: str, order: Sequence[str]) -> str:
    """order는 높은 수준부터 적는다. 가장 낮은 수준은 그대로 둔다."""
    return order[min(order.index(level) + 1, len(order) - 1)]


def apply_evidence_check(
    items: list[dict[str, Any]],
    sources: Sequence[str],
    cfg: ScoreConfig,
    level_key: str = "observed",
    high_levels: Sequence[str] = ("full", "mostly"),
    order: Sequence[str] = OBSERVED_ORDER,
) -> list[str]:
    """높은 판정의 근거가 비었거나 원문에 없으면 표시하고, 정책이 downgrade면 한 단계 낮춘다.

    items를 직접 고쳐 evidence_flag와 original_{level_key}를 남기고, 문제가 된 항목의 id나 name을 반환한다.
    """
    flagged: list[str] = []
    for item in items:
        level = item[level_key]
        item["evidence_flag"] = None
        item[f"original_{level_key}"] = None
        evidence = item["evidence"]
        if level not in high_levels or evidence_found(evidence, sources):
            continue
        item["evidence_flag"] = "not_in_source" if norm_for_match(evidence) else "empty"
        if cfg.evidence_policy == "downgrade":
            item[f"original_{level_key}"] = level
            item[level_key] = downgrade_one_step(level, order)
        flagged.append(item["id"] if "id" in item else item["name"])
    return flagged
