"""평가 기준 JSON의 규칙 키 중 코드가 쓰는 것을 시작할 때 검사한다."""

import re
from collections.abc import Mapping
from typing import Any

from app.domain.scoring import OBSERVED_ORDER
from app.enums import InterviewType
from app.rubrics.models import Task

# 준거와 이어지지 않는 꼬리질문 템플릿의 ID
HYPOTHETICAL_PROBE = "HYPOTHETICAL"
# 경험 질문 생성 프롬프트에 넣는 규칙 순서
QUESTION_RULE_KEYS = (
    "claim_routing",
    "past_behavior_first",
    "evidence",
    "diversity",
    "coverage",
    "fallback",
    "forbidden",
    "hint",
)
_COMMON_KEYS = ("_stt_rules", "_keyword_rules", "_feedback_rules")
_TYPE_KEYS: Mapping[InterviewType, Mapping[str, tuple[str, ...]]] = {
    InterviewType.EXPERIENCE: {"_question_rules": QUESTION_RULE_KEYS},
    InterviewType.PERSONALITY: {
        "_question_rules": ("values_question", "values_question_count", "values_extract", "values_definition"),
        "_star_probes": ("S_T", "A", "R", "L", "no_experience"),
    },
    InterviewType.CS: {
        "_followup_policy": ("max_depth", "correct_keyword_ratio", "similarity_threshold", "correct", "partial"),
        "_keyword_scoring": ("ratio_to_observed",),
    },
}


def check_rules(
    interview_type: InterviewType, common_rules: Mapping[str, Any], type_rules: Mapping[str, Any], task: Task
) -> None:
    missing = [key for key in _COMMON_KEYS if key not in common_rules]
    for group, keys in _TYPE_KEYS.get(interview_type, {}).items():
        missing += [f"{group}.{key}" for key in keys if key not in type_rules.get(group, {})]
    if missing:
        raise ValueError(f"규칙 키 누락: {missing}")
    if interview_type is InterviewType.CS:
        _check_cs(type_rules)
    if interview_type is InterviewType.PERSONALITY:
        _check_personality(type_rules)
    if interview_type is InterviewType.EXPERIENCE:
        _check_probe_templates(type_rules.get("_probe_templates", {}), task)


def _check_cs(rules: Mapping[str, Any]) -> None:
    policy = rules["_followup_policy"]
    threshold = policy["similarity_threshold"]
    if not isinstance(policy["max_depth"], int) or policy["max_depth"] < 0:
        raise ValueError("_followup_policy.max_depth는 0 이상 정수여야 함")
    if not 0 <= policy["correct_keyword_ratio"] <= 100:
        raise ValueError("_followup_policy.correct_keyword_ratio는 0~100이어야 함")
    if threshold is not None and not -1 <= threshold <= 1:
        raise ValueError("_followup_policy.similarity_threshold는 null이거나 -1~1이어야 함")
    table = rules["_keyword_scoring"]["ratio_to_observed"]
    thresholds = [ratio for ratio, _ in table]
    if thresholds != sorted(set(thresholds), reverse=True) or thresholds[-1:] != [0]:
        raise ValueError("ratio_to_observed 기준은 내림차순이고 마지막이 0이어야 함")
    if unknown := {level for _, level in table} - set(OBSERVED_ORDER):
        raise ValueError(f"ratio_to_observed에 없는 관찰 수준: {sorted(unknown)}")


def _check_personality(rules: Mapping[str, Any]) -> None:
    question_rules = rules["_question_rules"]
    if not re.search(r"'[^']*\{\{ value \}\}[^']*'", question_rules["values_question"]):
        raise ValueError("_question_rules.values_question에 따옴표로 묶은 {{ value }} 문장이 없음")
    count = question_rules["values_question_count"]
    if not all(isinstance(count.get(key), int) and count[key] > 0 for key in ("max_total_for_one", "max")):
        raise ValueError("_question_rules.values_question_count는 양의 정수 max_total_for_one, max여야 함")


def _check_probe_templates(templates: Mapping[str, Any], task: Task) -> None:
    """확정된 템플릿만 들어온다. ID를 잘못 적으면 그 질문이 조용히 나가지 않으므로 막는다."""
    known = {item for unit in task.job_competencies for item in unit.criterion_ids} | {HYPOTHETICAL_PROBE}
    if unknown := set(templates) - known:
        raise ValueError(f"_probe_templates에 없는 준거: {sorted(unknown)}")
    if blank := [key for key, text in templates.items() if not isinstance(text, str) or not text.strip()]:
        raise ValueError(f"_probe_templates 문장이 비어 있음: {sorted(blank)}")
