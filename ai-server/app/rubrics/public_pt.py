"""공기업 PT 데이터(pt_tasks.json). NCS 발표과제마다 지시문·배경자료·직무 능력단위·직업기초능력을 담는다.

사기업 PT는 기사 하나로 과제를 만들지만, 공기업 PT는 고정 과제 중 하나를 고른다.
지원자 서류가 있어야 판정할 수 있는 과제(uses_candidate_documents)는 아직 서류를 받지 않아 내놓지 않는다.
"""

from dataclasses import dataclass, replace
from functools import cache
from typing import Any

from app.domain.scoring import ScoreConfig
from app.prompts.public import pt as prompts
from app.prompts.public.common import PROMPT_VERSION
from app.rubrics.models import RubricBundle, Unit


@dataclass(frozen=True)
class PublicPt:
    """data는 원본 프롬프트 함수에 그대로 넘기는 dict다."""

    data: dict[str, Any]
    scoring: ScoreConfig

    @property
    def offered(self) -> list[dict[str, Any]]:
        """회원에게 내놓는 과제. 서류가 필요한 과제는 뺀다."""
        return [task for task in self.data["tasks"] if not task["uses_candidate_documents"]]

    def task(self, task_id: str) -> dict[str, Any]:
        """내놓는 과제만 찾는다. 없으면 KeyError다."""
        for task in self.offered:
            if task["id"] == task_id:
                return task
        raise KeyError(task_id)


def units(task: dict[str, Any]) -> tuple[Unit, ...]:
    """과제의 직무 능력단위. 원본 weight가 null이면 균등 배분이다."""
    competencies = task["job_competencies"]
    return tuple(
        Unit.model_validate({**unit, "weight": unit["weight"] or 1 / len(competencies)}) for unit in competencies
    )


@cache
def load_public_pt() -> PublicPt:
    data = prompts.load_tasks()
    # 원본 점수 계산에는 가정형 상한이 없다. full이면 상한이 걸리지 않는다.
    scoring = ScoreConfig.from_scoring({"situational_cap": "full", **data["_scoring"]})
    return PublicPt(data, scoring)


def public_pt_bundle(private: RubricBundle, data: PublicPt) -> RubricBundle:
    """섹션 점수에 쓰는 묶음. 사기업 PT 묶음에서 능력단위·점수 설정·버전만 바꾼다.

    과제마다 능력단위 ID가 U1·U2로 같아서, 섹션 점수는 ID별로 모아 균등 가중한다.
    한 회차는 과제 하나라 없는 단위는 측정되지 않은 단위로 빠진다.
    """
    found: dict[str, Unit] = {}
    for task in data.offered:
        for unit in units(task):
            found.setdefault(unit.unit_id, unit)
    shared = tuple(unit.model_copy(update={"weight": 1 / len(found)}) for unit in found.values())
    task = private.task.model_copy(update={"job_competencies": shared})
    return replace(private, task=task, scoring=data.scoring, version=f"public-pt/{PROMPT_VERSION}")
