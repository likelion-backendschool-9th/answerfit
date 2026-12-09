"""유형이 함께 쓰는 판정 후처리."""

from collections.abc import Mapping, Sequence
from typing import Any, Protocol

from app.core.errors import AppError, ErrorCode
from app.domain.evidence import apply_evidence_check
from app.domain.scoring import ScoreConfig
from app.domain.text import unescape_data
from app.enums import QuestionKind
from app.prompts.blocks import DELIVERY_KEYS
from app.schemas.judgment import DeliveryJudgment


class _Turn(Protocol):
    question_id: int
    kind: QuestionKind


def require_single_thread(main_question_id: int, turns: Sequence[_Turn]) -> None:
    """다른 메인 질문의 답변이 섞이면 잘못된 요청이다."""
    main, *follow_ups = turns
    if main.kind is not QuestionKind.MAIN or main.question_id != main_question_id:
        raise AppError(ErrorCode.INVALID_INPUT, "첫 턴이 메인 질문이 아니다")
    if any(turn.kind is not QuestionKind.FOLLOW_UP for turn in follow_ups):
        raise AppError(ErrorCode.INVALID_INPUT, "다른 메인 질문이 섞여 있다")


def judge_delivery(
    judged: Mapping[str, Mapping[str, Any]],
    answers: Sequence[str],
    cfg: ScoreConfig,
    delivery_keys: Mapping[str, str] = DELIVERY_KEYS,
) -> list[DeliveryJudgment]:
    """근거가 없거나 답변에 없는 상은 중으로 낮춘다. delivery_keys는 {하위능력 이름: 스키마 키}다."""
    items = [{"name": name, **judged[key]} for name, key in delivery_keys.items()]
    for item in items:
        item["evidence"] = unescape_data(item["evidence"]).strip()
        item["llm_level"] = item["level"]
    apply_evidence_check(items, answers, cfg, level_key="level", high_levels=("상",), order=("상", "중", "하"))
    return [
        DeliveryJudgment(
            name=item["name"],
            level=item["level"],
            original_level=item["llm_level"],
            evidence=item["evidence"],
            evidence_flag=item["evidence_flag"],
        )
        for item in items
    ]
