"""평가 기준 JSON을 읽고 검증한다. 하나라도 어기면 서버가 뜨지 않는다."""

import json
from pathlib import Path
from typing import Any

from pydantic import TypeAdapter

from app.core.errors import AppError, ErrorCode
from app.domain.precheck import PrecheckConfig
from app.domain.scoring import ScoreConfig
from app.enums import CompanyType, InterviewType
from app.rubrics.models import CommonRubric, RubricBundle, Task, TypeRubric
from app.rubrics.public_experience import load_public_experience, public_bundle
from app.rubrics.public_pt import load_public_pt, public_pt_bundle
from app.rubrics.rules import check_rules

DATA_DIR = Path(__file__).parent / "data"

# 전용 필드로 읽지 않고 rules에 그대로 담는 `_` 키. 여기 없는 `_` 키는 문서용이라 읽지 않는다.
_RULE_KEYS = (
    "_fairness",
    "_prompt_rules",
    "_feedback_rules",
    "_stt_rules",
    "_keyword_rules",
    "_question_rules",
    "_probe_rules",
    "_star_probes",
    "_followup_policy",
    "_keyword_scoring",
    "_category_map",
    "_experience_fit_rules",
    "_probe_templates",
    "_qna_rules",
)
# 키워드 비율로 코드가 계산해 LLM 판정용 _level_guide가 없는 능력단위 (20_cs)
_CODE_SCORED_UNITS = {InterviewType.CS: {"U2"}}
_WEIGHT_TOLERANCE = 1e-9


def load_bundles(data_dir: Path = DATA_DIR) -> dict[tuple[InterviewType, CompanyType], RubricBundle]:
    """파일이 있는 (유형, 트랙)만 담는다."""
    bundles = {}
    for company_type in CompanyType:
        track_dir = data_dir / company_type.value.lower()
        for interview_type in InterviewType:
            path = track_dir / f"{interview_type.value.lower()}.json"
            if not path.exists():
                continue
            try:
                bundles[interview_type, company_type] = _load_bundle(path, interview_type, company_type)
            except (OSError, ValueError, TypeError, AttributeError) as exc:
                message = f"평가 기준 {company_type}/{interview_type}을 읽지 못했다: {exc}"
                raise AppError(ErrorCode.CONFIG_INVALID, message) from exc
    _add_public(bundles, data_dir)
    return bundles


def _add_public(bundles: dict[tuple[InterviewType, CompanyType], RubricBundle], data_dir: Path) -> None:
    """공기업은 경험면접과 PT만 자기 평가 기준이 있다. CS·인성은 공기업 기준이 없어 사기업 기준으로 진행·평가한다."""
    for interview_type in (InterviewType.CS, InterviewType.PERSONALITY):
        if (private := bundles.get((interview_type, CompanyType.PRIVATE))) is not None:
            bundles.setdefault((interview_type, CompanyType.PUBLIC), private)
    private = bundles.get((InterviewType.EXPERIENCE, CompanyType.PRIVATE))
    if private is not None and (data_dir / "public" / "exp_guide.json").exists():
        try:
            bundles[InterviewType.EXPERIENCE, CompanyType.PUBLIC] = public_bundle(private, load_public_experience())
        except (OSError, ValueError, TypeError, KeyError) as exc:
            raise AppError(ErrorCode.CONFIG_INVALID, f"공기업 경험면접 기준을 읽지 못했다: {exc}") from exc
    private = bundles.get((InterviewType.PT, CompanyType.PRIVATE))
    if private is not None and (data_dir / "public" / "pt_tasks.json").exists():
        try:
            bundles[InterviewType.PT, CompanyType.PUBLIC] = public_pt_bundle(private, load_public_pt())
        except (OSError, ValueError, TypeError, KeyError) as exc:
            raise AppError(ErrorCode.CONFIG_INVALID, f"공기업 PT 기준을 읽지 못했다: {exc}") from exc


def _load_bundle(path: Path, interview_type: InterviewType, company_type: CompanyType) -> RubricBundle:
    common = CommonRubric.model_validate(_read(path.with_name("common.json")))
    type_rubric = TypeRubric.model_validate(_read(path))
    glossary = TypeAdapter(dict[str, str]).validate_python(_read_json(path.with_name("stt_glossary.json")))
    task = _pick_task(type_rubric, company_type)
    _check_units(task, type_rubric, _CODE_SCORED_UNITS.get(interview_type, set()))
    if task.basic_competency not in common.basic_competencies:
        raise ValueError(f"basic_competency가 common.json에 없음: {task.basic_competency}")
    check_rules(interview_type, common.rules, type_rubric.rules, task)
    min_chars = type_rubric.precheck.min_chars if type_rubric.precheck else common.precheck.min_chars
    return RubricBundle(
        common=common,
        type_rubric=type_rubric,
        task=task,
        scoring=ScoreConfig.from_scoring(common.scoring),
        precheck=PrecheckConfig(min_chars, common.precheck.evasive_phrases),
        profile=common.prompt_profile,
        stt_glossary=glossary,
        version=f"{common.version}/{type_rubric.version}",
    )


def _read_json(path: Path) -> Any:
    return json.loads(path.read_text(encoding="utf-8"))


def _read(path: Path) -> dict[str, Any]:
    raw = _read_json(path)
    level_guide = raw.get("_level_guide")
    if level_guide is not None:
        raw["_level_guide"] = _drop_notes(level_guide)
    return {**raw, "rules": {key: _drop_notes(raw[key]) for key in _RULE_KEYS if key in raw}}


def _drop_notes(value: Any) -> Any:
    """규칙 안의 _note처럼 `_`로 시작하는 문서용 키를 뺀다."""
    if isinstance(value, dict):
        return {key: _drop_notes(child) for key, child in value.items() if not key.startswith("_")}
    return value


def _pick_task(type_rubric: TypeRubric, company_type: CompanyType) -> Task:
    tasks = [task for task in type_rubric.tasks if task.track == company_type]
    if len(tasks) != 1:
        raise ValueError(f"{company_type} task는 하나여야 하는데 {len(tasks)}개임")
    return tasks[0]


def _check_units(task: Task, type_rubric: TypeRubric, code_scored: set[str]) -> None:
    unit_ids = [unit.unit_id for unit in task.job_competencies]
    criterion_ids = [criterion_id for unit in task.job_competencies for criterion_id in unit.criterion_ids]
    for name, ids in (("unit_id", unit_ids), ("준거 ID", criterion_ids)):
        if len(set(ids)) != len(ids):
            raise ValueError(f"{name} 중복: {sorted({item for item in ids if ids.count(item) > 1})}")
    total = sum(unit.weight for unit in task.job_competencies)
    if abs(total - 1) > _WEIGHT_TOLERANCE:
        raise ValueError(f"능력단위 weight 합이 1이 아님: {total}")
    if missing := set(unit_ids) - set(type_rubric.level_guide) - code_scored:
        raise ValueError(f"_level_guide에 없는 능력단위: {sorted(missing)}")
