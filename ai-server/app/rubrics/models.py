"""평가 기준 JSON을 읽은 불변 객체."""

from collections.abc import Mapping
from dataclasses import dataclass
from fractions import Fraction
from typing import Any

from pydantic import BaseModel, ConfigDict, Field

from app.domain.precheck import PrecheckConfig
from app.domain.scoring import ScoreConfig, to_fraction


class _Frozen(BaseModel):
    """선언한 키만 읽는다. _note, _draft 같은 문서용 키는 무시한다."""

    model_config = ConfigDict(frozen=True, extra="ignore")


class Criterion(_Frozen):
    id: str
    text: str


class Element(_Frozen):
    name: str
    criteria: tuple[Criterion, ...] = Field(min_length=1)


class Unit(_Frozen):
    unit_id: str
    unit: str
    weight: float = Field(gt=0)
    definition: str
    elements: tuple[Element, ...] = Field(min_length=1)
    focus_points: tuple[str, ...]

    @property
    def criterion_ids(self) -> tuple[str, ...]:
        return tuple(criterion.id for element in self.elements for criterion in element.criteria)


class Task(_Frozen):
    id: str
    track: str
    title: str
    instruction: str
    background: str
    job_competencies: tuple[Unit, ...] = Field(min_length=1)
    basic_competency: str
    notes: tuple[str, ...] = Field(alias="_notes")

    @property
    def weights(self) -> dict[str, Fraction]:
        return {unit.unit_id: to_fraction(unit.weight) for unit in self.job_competencies}


class SubAbilityLevels(_Frozen):
    high: str = Field(alias="상")
    middle: str = Field(alias="중")
    low: str = Field(alias="하")


class SubAbility(_Frozen):
    name: str
    levels: SubAbilityLevels


class BasicCompetency(_Frozen):
    definition: str
    sub_abilities: tuple[SubAbility, ...] = Field(min_length=1)
    focus_points: tuple[str, ...]


class PromptProfile(_Frozen):
    """트랙마다 바뀌는 프롬프트 문장."""

    service_context: str = Field(min_length=1)
    interviewer_tone: str = Field(min_length=1)
    blind_items: tuple[str, ...] = Field(min_length=1)


class CommonPrecheck(_Frozen):
    min_chars: int = Field(gt=0)
    evasive_phrases: tuple[str, ...]


class TypePrecheck(_Frozen):
    """유형별로 min_chars만 덮어쓸 수 있다."""

    min_chars: int = Field(gt=0)


class LevelGuide(_Frozen):
    full: str
    mostly: str
    partial: str
    none: str


class Anchor(_Frozen):
    answer: str
    note: str = ""


class AnchorExamples(_Frozen):
    full: tuple[Anchor, ...]
    mostly: tuple[Anchor, ...]
    partial: tuple[Anchor, ...]
    none: tuple[Anchor, ...]


class CommonRubric(_Frozen):
    """rules에는 로더의 화이트리스트에 있는 나머지 `_` 키를 담는다."""

    version: str = Field(alias="_version", min_length=1)
    scoring: Mapping[str, Any] = Field(alias="_scoring")
    precheck: CommonPrecheck = Field(alias="_precheck")
    prompt_profile: PromptProfile = Field(alias="_prompt_profile")
    basic_competencies: Mapping[str, BasicCompetency]
    rules: Mapping[str, Any]


class TypeRubric(_Frozen):
    """rules에는 로더의 화이트리스트에 있는 나머지 `_` 키를 담는다."""

    version: str = Field(alias="_version", min_length=1)
    precheck: TypePrecheck | None = Field(default=None, alias="_precheck")
    level_guide: Mapping[str, LevelGuide] = Field(alias="_level_guide")
    anchor_examples: AnchorExamples = Field(alias="_anchor_examples")
    tasks: tuple[Task, ...]
    rules: Mapping[str, Any]


@dataclass(frozen=True)
class RubricBundle:
    """(면접 유형, 트랙) 하나에 필요한 기준 전부."""

    common: CommonRubric
    type_rubric: TypeRubric
    task: Task
    scoring: ScoreConfig
    precheck: PrecheckConfig
    profile: PromptProfile
    stt_glossary: Mapping[str, str]
    version: str

    @property
    def basic_competency(self) -> BasicCompetency:
        return self.common.basic_competencies[self.task.basic_competency]
