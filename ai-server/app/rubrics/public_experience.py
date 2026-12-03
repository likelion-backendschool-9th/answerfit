"""공기업 경험면접 데이터(exp_guide.json). 직무(트랙)별 NCS 능력단위와 평가 기준, 점수 설정을 담는다.

주 질문은 사기업 생성기가 서류로 만들고 목표만 NCS 능력단위로 바꾼다. 은행의 주 질문은 쓰지 않는다.
직업기초능력 능력단위는 서류 질문의 목표로 삼지 않아 직무 점수만 매긴다(partial).
"""

import re
from collections import Counter
from collections.abc import Iterable, Mapping
from dataclasses import dataclass, replace
from functools import cache
from typing import Any

from app.domain.scoring import ScoreConfig
from app.prompts.public import experience as prompts
from app.prompts.public.common import PROMPT_VERSION
from app.rubrics.models import RubricBundle, Unit

# 정보기술개발. 서류로 직무를 가르지 못하면 이 직무로 본다.
DEFAULT_TRACK = "ITD"
_TOKEN = re.compile(r"[가-힣A-Za-z]{2,}")


@dataclass(frozen=True)
class PublicExperience:
    """bank·guide는 원본 프롬프트 함수에 그대로 넘기는 dict다."""

    bank: dict[str, Any]
    guide: dict[str, Any]
    scoring: ScoreConfig
    tracks: Mapping[str, tuple[str, ...]]
    max_probes: int
    vocab: Mapping[str, frozenset[str]]

    def unit(self, unit_id: str) -> dict[str, Any]:
        """원본 find_unit과 같다. 직무 능력단위면 kind가 job이다."""
        for track in self.bank["tracks"]:
            for unit in track["job_units"]:
                if unit["unit_id"] == unit_id:
                    return {**unit, "kind": "job"}
            for unit in track["basic_units"].values():
                if unit["unit_id"] == unit_id:
                    return {**unit, "kind": "basic"}
        raise KeyError(unit_id)

    def detect_track(self, texts: Iterable[str]) -> str:
        """서류에 한 직무에만 나오는 낱말이 더 많이 나온 직무. 같으면 DEFAULT_TRACK이다."""
        found = Counter(token for text in texts for token in _TOKEN.findall(text))
        vocab = self.vocab
        scores = {
            code: sum(found[token] for token in words - set().union(*(v for c, v in vocab.items() if c != code)))
            for code, words in vocab.items()
        }
        best = max(scores.values())
        winners = [code for code, score in scores.items() if score == best]
        return winners[0] if len(winners) == 1 else DEFAULT_TRACK


@cache
def load_public_experience() -> PublicExperience:
    bank, guide = prompts.load_data()
    # 원본 점수 계산에는 가정형 상한이 없다. full이면 상한이 걸리지 않는다.
    scoring = ScoreConfig.from_scoring({"situational_cap": "full", **bank["_scoring"]})
    tracks = {track["code"]: tuple(unit["unit_id"] for unit in track["job_units"]) for track in bank["tracks"]}
    # 원본 max_probes와 같은 기본값이다.
    max_probes = bank["_scoring"].get("max_probes_per_question", 3)
    return PublicExperience(bank, guide, scoring, tracks, max_probes, _track_vocab(bank))


def _track_vocab(bank: Mapping[str, Any]) -> dict[str, frozenset[str]]:
    vocab = {}
    for track in bank["tracks"]:
        texts = [
            text
            for unit in track["job_units"]
            for text in (
                unit["unit"],
                *unit["focus_points"],
                *(criterion["text"] for element in unit["elements"] for criterion in element["criteria"]),
            )
        ]
        vocab[track["code"]] = frozenset(token for text in texts for token in _TOKEN.findall(text))
    return vocab


def public_bundle(private: RubricBundle, data: PublicExperience) -> RubricBundle:
    """사기업 경험면접 묶음에서 능력단위·점수 설정·버전만 공기업 것으로 바꾼다. 질문 규칙과 말투는 사기업 것이다."""
    unit_ids = [unit_id for ids in data.tracks.values() for unit_id in ids]
    # 원본에서 weight가 null이면 균등 배분이다. 섹션 점수는 측정된 능력단위끼리 다시 정규화한다.
    units = tuple(Unit.model_validate({**data.unit(unit_id), "weight": 1 / len(unit_ids)}) for unit_id in unit_ids)
    criteria = [criterion_id for unit in units for criterion_id in unit.criterion_ids]
    if len(set(criteria)) != len(criteria):
        raise ValueError("공기업 경험면접 준거 ID 중복")
    task = private.task.model_copy(update={"job_competencies": units})
    return replace(private, task=task, scoring=data.scoring, version=f"public-experience/{PROMPT_VERSION}")


def track_bundle(bundle: RubricBundle, data: PublicExperience, track: str) -> RubricBundle:
    """질문 생성에 쓰는 묶음. 고른 직무의 능력단위만 남긴다."""
    ids = set(data.tracks[track])
    units = tuple(unit for unit in bundle.task.job_competencies if unit.unit_id in ids)
    return replace(bundle, task=bundle.task.model_copy(update={"job_competencies": units}))
