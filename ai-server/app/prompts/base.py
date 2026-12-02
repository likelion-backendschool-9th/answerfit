"""렌더링된 프롬프트."""

import hashlib
from dataclasses import dataclass


@dataclass(frozen=True)
class RenderedPrompt:
    """평가 기준을 쓰지 않는 프롬프트는 rubric_version이 None이다."""

    prompt_id: str
    prompt_version: str
    system: str
    user: str
    rubric_version: str | None = None

    @property
    def prompt_hash(self) -> str:
        """판정 결과와 함께 저장해 어떤 프롬프트로 판정했는지 확인하는 해시."""
        return hashlib.sha256((self.system + self.user).encode("utf-8")).hexdigest()[:16]
