"""유형이 함께 쓰는 판정 모델."""

from typing import Literal

from app.schemas.base import CamelModel

EvidenceFlag = Literal["empty", "not_in_source"]
DeliveryLevel = Literal["상", "중", "하", "none", "not_observed"]


class DeliveryJudgment(CamelModel):
    """original_level은 코드가 고치기 전의 LLM 판정이다."""

    name: str
    level: DeliveryLevel
    original_level: DeliveryLevel
    evidence: str
    evidence_flag: EvidenceFlag | None
