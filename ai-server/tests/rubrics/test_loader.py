import json
import shutil
from collections.abc import Callable
from pathlib import Path
from typing import Any

import pytest

from app.core.errors import AppError, ErrorCode
from app.domain.schema_builder import (
    assert_strict,
    criteria_object,
    named_levels_object,
    object_to_items,
    strict_schema,
)
from app.enums import CompanyType, InterviewType, ObservedLevel
from app.main import create_app
from app.rubrics.loader import DATA_DIR, load_bundles
from app.rubrics.models import RubricBundle
from app.rubrics.registry import RubricRegistry
from tests.fakes import EMBEDDING, PROVIDER_MODELS, make_settings

PRIVATE_TYPES = list(InterviewType)


def load(interview_type: InterviewType = InterviewType.EXPERIENCE, data_dir: Path = DATA_DIR) -> RubricBundle:
    return load_bundles(data_dir)[interview_type, CompanyType.PRIVATE]


def edit(data_dir: Path, name: str, change: Callable[[Any], object]) -> None:
    path = data_dir / "private" / f"{name}.json"
    data = json.loads(path.read_text(encoding="utf-8"))
    change(data)
    path.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")


@pytest.fixture
def data_dir(tmp_path: Path) -> Path:
    return Path(shutil.copytree(DATA_DIR, tmp_path / "data"))


def test_loads_private_rubrics() -> None:
    public = {(InterviewType.EXPERIENCE, CompanyType.PUBLIC), (InterviewType.CS, CompanyType.PUBLIC)}
    public.add((InterviewType.PERSONALITY, CompanyType.PUBLIC))
    public.add((InterviewType.PT, CompanyType.PUBLIC))
    private = {(interview_type, CompanyType.PRIVATE) for interview_type in PRIVATE_TYPES}
    assert set(load_bundles()) == private | public
    bundle = load()
    assert bundle.version == "private-v4-2026-12-01/private-experience-v4-2026-12-01"
    assert [unit.unit_id for unit in bundle.task.job_competencies] == ["U1", "U2", "U3", "U4", "U5"]
    assert bundle.scoring.situational_cap == "mostly"
    assert bundle.precheck.min_chars == 20
    assert {"학점", "종교", "건강"} <= set(bundle.profile.blind_items)
    assert bundle.stt_glossary["스프링 부트"] == "Spring Boot"
    assert [sub.name for sub in bundle.basic_competency.sub_abilities] == ["두괄식 응답", "구조화", "용어 정확성"]
    assert load(InterviewType.PT).task.basic_competency == "발표 전달력"


def test_reads_only_whitelisted_underscore_keys() -> None:
    for interview_type in PRIVATE_TYPES:
        bundle = load(interview_type)
        assert "_sources" not in {**bundle.type_rubric.rules, **bundle.common.rules}
        dumped = bundle.type_rubric.model_dump_json()
        assert '"_draft"' not in dumped and '"_note"' not in dumped
        assert bundle.type_rubric.anchor_examples.full == ()
    assert "U1" in load().type_rubric.level_guide
    assert load(InterviewType.CS).type_rubric.rules["_followup_policy"]["max_depth"] == 2
    assert load().common.rules["_fairness"]


def test_unregistered_track_is_422() -> None:
    bundles = load_bundles()
    registry = RubricRegistry({key: bundle for key, bundle in bundles.items() if key[1] is CompanyType.PRIVATE})
    assert registry.get(InterviewType.CS, CompanyType.PRIVATE).task.id == "CS-PRIVATE"
    with pytest.raises(AppError) as caught:
        registry.get(InterviewType.PT, CompanyType.PUBLIC)
    assert (caught.value.code, caught.value.code.http_status) == (ErrorCode.TRACK_NOT_SUPPORTED, 422)


def test_public_uses_private_cs_and_personality() -> None:
    """공기업 CS·인성 기준이 없어 사기업 기준을 그대로 쓴다."""
    bundles = load_bundles()
    for interview_type in (InterviewType.CS, InterviewType.PERSONALITY):
        assert bundles[interview_type, CompanyType.PUBLIC] is bundles[interview_type, CompanyType.PRIVATE]


def test_public_experience_has_ncs_units() -> None:
    bundle = load_bundles()[InterviewType.EXPERIENCE, CompanyType.PUBLIC]
    ids = [unit.unit_id for unit in bundle.task.job_competencies]
    assert ids[0] == "ITO-J01" and "ITD-J15" in ids and len(ids) == 24
    assert bundle.scoring.level_score["우수"] == 80
    assert bundle.version.startswith("public-experience/")


def test_missing_type_file_is_not_registered(data_dir: Path) -> None:
    (data_dir / "private" / "pt.json").unlink()
    assert (InterviewType.PT, CompanyType.PRIVATE) not in load_bundles(data_dir)


def test_type_precheck_overrides_min_chars(data_dir: Path) -> None:
    edit(data_dir, "cs", lambda data: data.update({"_precheck": {"min_chars": 10}}))
    assert load(InterviewType.CS, data_dir).precheck.min_chars == 10
    assert load(InterviewType.EXPERIENCE, data_dir).precheck.min_chars == 20


def unit(data: Any, index: int = 0) -> Any:
    return data["tasks"][0]["job_competencies"][index]


@pytest.mark.parametrize(
    ("name", "change", "expected"),
    [
        ("experience", lambda d: unit(d).update(weight=0.2), "weight 합"),
        ("experience", lambda d: unit(d, 1).update(unit_id="U1"), "unit_id 중복"),
        ("experience", lambda d: unit(d)["elements"][0]["criteria"][0].update(id="U2-C1"), "준거 ID 중복"),
        ("experience", lambda d: d["_level_guide"].pop("U3"), "U3"),
        ("experience", lambda d: d["_level_guide"]["U3"].pop("mostly"), "mostly"),
        ("cs", lambda d: d["_level_guide"].pop("U1"), "U1"),
        ("experience", lambda d: d["tasks"][0].update(basic_competency="없는 능력"), "없는 능력"),
        ("experience", lambda d: d["tasks"][0].update(track="PUBLIC"), "0개"),
        ("experience", lambda d: d["tasks"].append(d["tasks"][0]), "2개"),
        ("experience", lambda d: d.pop("_version"), "_version"),
        ("experience", lambda d: d["_anchor_examples"].pop("full"), "full"),
        ("common", lambda d: d.pop("_version"), "_version"),
        ("common", lambda d: d.pop("_prompt_profile"), "_prompt_profile"),
        ("common", lambda d: d["_scoring"].pop("situational_cap"), "situational_cap"),
        ("common", lambda d: d["_scoring"].pop("merge_policy"), "merge_policy"),
        ("common", lambda d: d["_precheck"].pop("min_chars"), "min_chars"),
    ],
)
def test_invalid_rubric_stops_startup(
    data_dir: Path, name: str, change: Callable[[Any], object], expected: str
) -> None:
    edit(data_dir, name, change)
    with pytest.raises(AppError) as caught:
        create_app(make_settings(), PROVIDER_MODELS, EMBEDDING, data_dir)
    assert caught.value.code is ErrorCode.CONFIG_INVALID
    assert expected in caught.value.message


@pytest.mark.parametrize("content", [None, "{", "[]"])
@pytest.mark.parametrize("name", ["common.json", "stt_glossary.json"])
def test_broken_or_missing_shared_file_stops_startup(data_dir: Path, name: str, content: str | None) -> None:
    path = data_dir / "private" / name
    path.unlink() if content is None else path.write_text(content, encoding="utf-8")
    with pytest.raises(AppError) as caught:
        load_bundles(data_dir)
    assert caught.value.code is ErrorCode.CONFIG_INVALID


@pytest.mark.parametrize("interview_type", PRIVATE_TYPES)
@pytest.mark.parametrize("with_basis", [False, True])
def test_judgment_schema_from_every_rubric_is_strict(interview_type: InterviewType, with_basis: bool) -> None:
    bundle = load(interview_type)
    ids = [criterion_id for unit in bundle.task.job_competencies for criterion_id in unit.criterion_ids]
    criteria = criteria_object(ids, ObservedLevel, with_basis=with_basis)
    names = [sub.name for sub in bundle.basic_competency.sub_abilities]
    assert_strict(strict_schema("judgment", {"criteria": criteria, "delivery": named_levels_object(names, "상중하")}))
    expected = ["evidence", "reasoning", *(["basis"] if with_basis else []), "observed"]
    assert list(criteria["properties"]) == ids
    assert list(criteria["properties"][ids[0]]["properties"]) == expected


def test_object_to_items() -> None:
    assert object_to_items({"U1-C1": {"observed": "full"}}) == [{"id": "U1-C1", "observed": "full"}]


@pytest.mark.parametrize(
    ("name", "change"),
    [
        ("common", lambda data: data.pop("_feedback_rules")),
        ("experience", lambda data: data["_question_rules"].pop("hint")),
        ("experience", lambda data: data["_probe_templates"].update({"U9-C1": "질문"})),
        ("experience", lambda data: data["_probe_templates"].update({"U1-C1": " "})),
        ("personality", lambda data: data["_question_rules"].pop("values_extract")),
        ("personality", lambda data: data["_question_rules"].update({"values_question": "따옴표 없음"})),
        ("personality", lambda data: data["_question_rules"].update({"values_question_count": {"max": 0}})),
        ("personality", lambda data: data["_star_probes"].pop("A")),
        ("cs", lambda data: data["_followup_policy"].pop("correct_keyword_ratio")),
        ("cs", lambda data: data["_followup_policy"].update({"correct_keyword_ratio": 101})),
        ("cs", lambda data: data["_followup_policy"].update({"similarity_threshold": 2})),
        ("cs", lambda data: data["_followup_policy"].update({"max_depth": -1})),
        ("cs", lambda data: data["_keyword_scoring"].update({"ratio_to_observed": [[90, "full"], [30, "partial"]]})),
        ("cs", lambda data: data["_keyword_scoring"].update({"ratio_to_observed": [[0, "high"]]})),
    ],
)
def test_broken_rules_stop_startup(data_dir: Path, name: str, change: Callable[[Any], object]) -> None:
    edit(data_dir, name, change)
    with pytest.raises(AppError) as caught:
        load_bundles(data_dir)
    assert caught.value.code is ErrorCode.CONFIG_INVALID


def test_approved_probe_templates_load(data_dir: Path) -> None:
    edit(data_dir, "experience", lambda data: data["_probe_templates"].update(data["_probe_templates"]["_draft"]))
    templates = load(data_dir=data_dir).type_rubric.rules["_probe_templates"]
    assert len(templates) == 18 and "HYPOTHETICAL" in templates
