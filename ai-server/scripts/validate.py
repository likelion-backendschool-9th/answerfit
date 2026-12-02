"""정답지 CSV로 LLM 판정과 사람 판정의 일치도를 잰다. --run을 붙일 때만 실제 LLM을 부른다.

    uv run python -m scripts.validate 정답지.csv --run

CSV는 준거마다 한 줄이다. 같은 case_id의 둘째 줄부터는 문제와 답변 칸을 비워 둘 수 있다.
    필수: case_id, interview_type(EXPERIENCE|CS|PERSONALITY), question, answer, criterion_id, rater1, rater2, agreed
    선택: has_job_description(Y|N), core_values(;로 구분)
    CS 필수: category, model_answer, keywords(;로 구분)
rater1, rater2, agreed는 full, mostly, partial, none, not_observed 중 하나이고 비울 수 있다.
"""

import argparse
import asyncio
import csv
import sys
from collections import Counter, defaultdict
from collections.abc import Mapping, Sequence
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any
from uuid import uuid4

from fastapi import FastAPI

from app.core.errors import AppError
from app.domain.precheck import precheck
from app.domain.text import normalize_terms
from app.enums import CompanyType, InterviewType, ObservedLevel, QuestionKind
from app.main import create_app
from app.rubrics.loader import load_bundles
from app.rubrics.models import RubricBundle
from app.schemas.cs import CsTurnEvaluationRequest
from app.schemas.experience import ExperienceThreadRequest
from app.schemas.personality import PersonalityThreadRequest
from scripts.agreement import (
    Pair,
    bootstrap_interval,
    consistency,
    exact_rate,
    not_observed_rate,
    weighted_kappa,
)

QUESTION_ID = 1
_TYPES = (InterviewType.EXPERIENCE, InterviewType.CS, InterviewType.PERSONALITY)
_REQUIRED = ("case_id", "interview_type", "question", "answer", "criterion_id", "rater1", "rater2", "agreed")
_CS_REQUIRED = ("category", "model_answer", "keywords")
_LEVELS = {str(level) for level in ObservedLevel}


@dataclass(frozen=True)
class Label:
    """비운 판정은 빈 문자열이다."""

    rater1: str
    rater2: str
    agreed: str


@dataclass
class ValidationCase:
    case_id: str
    interview_type: InterviewType
    fields: Mapping[str, str]
    labels: dict[str, Label] = field(default_factory=dict)


# 준거 ID → 관찰 수준. 사전 검사에 걸려 판정하지 않았으면 비어 있다.
Levels = dict[str, str]


@dataclass(frozen=True)
class CaseResult:
    """runs는 성공한 판정, errors는 실패한 호출의 오류 코드다."""

    case: ValidationCase
    runs: list[Levels]
    errors: list[str]


def read_cases(path: Path, bundles: Mapping[InterviewType, RubricBundle]) -> list[ValidationCase]:
    """잘못된 줄이 하나라도 있으면 줄 번호와 함께 ValueError를 던진다."""
    with path.open(encoding="utf-8-sig", newline="") as file:
        reader = csv.DictReader(file)
        if missing := [name for name in _REQUIRED if name not in (reader.fieldnames or [])]:
            raise ValueError(f"없는 열: {missing}")
        rows = list(reader)
    cases: dict[str, ValidationCase] = {}
    for number, row in enumerate(rows, 2):
        values = {name: (value or "").strip() for name, value in row.items() if name is not None}
        try:
            _add_row(cases, values, bundles)
        except ValueError as exc:
            raise ValueError(f"{number}번째 줄: {exc}") from exc
    if not cases:
        raise ValueError("판정할 답변이 없음")
    return list(cases.values())


def _add_row(
    cases: dict[str, ValidationCase], row: Mapping[str, str], bundles: Mapping[InterviewType, RubricBundle]
) -> None:
    case_id = row["case_id"]
    if not case_id:
        raise ValueError("case_id가 비어 있음")
    if case_id not in cases:
        if row["interview_type"] not in {str(item) for item in _TYPES}:
            raise ValueError(f"interview_type이 잘못됨: {row['interview_type']}")
        interview_type = InterviewType(row["interview_type"])
        required = ("question", "answer", *(_CS_REQUIRED if interview_type is InterviewType.CS else ()))
        if blank := [name for name in required if not row.get(name)]:
            raise ValueError(f"비어 있는 칸: {blank}")
        cases[case_id] = ValidationCase(case_id, interview_type, row)
    case = cases[case_id]
    criterion_id = row["criterion_id"]
    known = {item for unit in bundles[case.interview_type].task.job_competencies for item in unit.criterion_ids}
    if criterion_id not in known:
        raise ValueError(f"평가 기준에 없는 준거: {criterion_id}")
    if criterion_id in case.labels:
        raise ValueError(f"준거가 중복됨: {criterion_id}")
    label = Label(row["rater1"], row["rater2"], row["agreed"])
    if wrong := {label.rater1, label.rater2, label.agreed} - _LEVELS - {""}:
        raise ValueError(f"판정 값이 잘못됨: {sorted(wrong)}")
    case.labels[criterion_id] = label


class Judge:
    """운영과 같은 서비스로 답변 하나를 판정한다."""

    def __init__(self, app: FastAPI, bundles: Mapping[InterviewType, RubricBundle]) -> None:
        self._app = app
        self._bundles = bundles

    async def judge(self, case: ValidationCase) -> Levels:
        if case.interview_type is InterviewType.CS:
            return await self._judge_cs(case)
        bundle = self._bundles[case.interview_type]
        answer = normalize_terms(case.fields["answer"], bundle.stt_glossary)
        result = precheck(answer, QuestionKind.MAIN, bundle.precheck, case.interview_type)
        units = [unit for unit in bundle.task.job_competencies if set(unit.criterion_ids) & set(case.labels)]
        body: dict[str, Any] = {
            "request_id": uuid4(),
            "company_type": CompanyType.PRIVATE,
            "thread": {
                "main_question_id": QUESTION_ID,
                "intent": "",
                "rubric_meta": {
                    "target_unit_ids": [unit.unit_id for unit in units],
                    "target_criteria_ids": list(case.labels),
                },
                "turns": [{**_turn(case), "precheck": result}],
            },
        }
        if case.interview_type is InterviewType.EXPERIENCE:
            has_jd = case.fields.get("has_job_description", "").upper() == "Y"
            request = ExperienceThreadRequest.model_validate({**body, "has_job_description": has_jd})
            response = await self._app.state.thread_evaluator.evaluate(request)
        else:
            values = _split(case.fields.get("core_values", ""))
            request = PersonalityThreadRequest.model_validate({**body, "core_values": values})
            response = await self._app.state.personality_thread_evaluator.evaluate(request)
        return {item.criterion_id: item.observed for item in response.criteria}

    async def _judge_cs(self, case: ValidationCase) -> Levels:
        request = CsTurnEvaluationRequest.model_validate(
            {
                "request_id": uuid4(),
                "company_type": CompanyType.PRIVATE,
                "main_question": {
                    "question_id": QUESTION_ID,
                    "text": case.fields["question"],
                    "category": case.fields["category"],
                    "model_answer": case.fields["model_answer"],
                    "keywords": _split(case.fields["keywords"]),
                },
                "current_turn": _turn(case),
                "follow_up_count": 0,
                "supplement_used": False,
                "stt_retry_count": 0,
            }
        )
        response = await self._app.state.cs_turn_evaluator.evaluate(request)
        return {item.criterion_id: item.observed for item in response.judgment.criteria} if response.judgment else {}


def _turn(case: ValidationCase) -> dict[str, Any]:
    return {
        "question_id": QUESTION_ID,
        "kind": QuestionKind.MAIN,
        "text": case.fields["question"],
        "answer_text": case.fields["answer"],
    }


def _split(text: str) -> list[str]:
    return [item.strip() for item in text.split(";") if item.strip()]


async def run_cases(judge: Judge, cases: Sequence[ValidationCase], repeats: int, concurrency: int) -> list[CaseResult]:
    """동시 호출 수를 제한해 대기 시간이 서비스의 시간 제한을 잡아먹지 않게 한다. 실패는 버리지 않고 남긴다."""
    semaphore = asyncio.Semaphore(concurrency)

    async def once(case: ValidationCase) -> Levels | str:
        async with semaphore:
            try:
                return await judge.judge(case)
            except AppError as exc:
                return exc.code

    async def repeat(case: ValidationCase) -> CaseResult:
        outcomes = await asyncio.gather(*(once(case) for _ in range(repeats)))
        return CaseResult(
            case,
            [outcome for outcome in outcomes if isinstance(outcome, dict)],
            [str(outcome) for outcome in outcomes if not isinstance(outcome, dict)],
        )

    return list(await asyncio.gather(*(repeat(case) for case in cases)))


def grades(levels: Levels, bundle: RubricBundle) -> dict[str, str]:
    """능력단위 등급. 측정된 준거가 없는 단위는 뺀다."""
    cfg = bundle.scoring
    result = {}
    for unit in bundle.task.job_competencies:
        values = cfg.measured_values(levels[item] for item in unit.criterion_ids if item in levels)
        if values:
            result[unit.unit_id] = cfg.level_of(cfg.exact_ratio(values))
    return result


def report(results: Sequence[CaseResult], bundles: Mapping[InterviewType, RubricBundle]) -> str:
    """유형마다 사람끼리의 일치도, LLM과 합의값의 일치도, 반복 일관성, 등급 분포를 적는다."""
    by_type: dict[InterviewType, list[CaseResult]] = defaultdict(list)
    for result in results:
        by_type[result.case.interview_type].append(result)
    return "\n\n".join(_report_type(name, items, bundles[name]) for name, items in by_type.items())


def _report_type(interview_type: InterviewType, results: Sequence[CaseResult], bundle: RubricBundle) -> str:
    human = [
        [(label.rater1, label.rater2) for label in item.case.labels.values() if label.rater1 and label.rater2]
        for item in results
    ]
    # 운영에서는 한 번만 판정하므로 첫 판정을 합의값과 비교한다.
    llm = [
        [
            (item.runs[0][criterion_id], label.agreed)
            for criterion_id, label in item.case.labels.items()
            if label.agreed and criterion_id in item.runs[0]
        ]
        for item in results
        if item.runs
    ]
    level_repeats = [value for item in results for value in _repeat_values(item.runs)]
    grade_runs = [[grades(run, bundle) for run in item.runs] for item in results]
    grade_repeats = [value for runs in grade_runs for value in _repeat_values(runs)]
    distribution = Counter(grade for runs in grade_runs for run in runs[:1] for grade in run.values())
    errors = Counter(code for item in results for code in item.errors)
    skipped = sum(1 for item in results if item.runs and not item.runs[0])
    lines = [
        f"## {interview_type}: 답변 {len(results)}건, 평가 기준 {bundle.version}",
        "[사람끼리] " + _agreement(human),
        "[LLM-합의값] " + _agreement(llm),
        f"[반복 일관성] 관찰 수준 {_mean(level_repeats)}, 등급 {_mean(grade_repeats)}",
        "[등급 분포] " + (", ".join(f"{name} {count}" for name, count in distribution.most_common()) or "없음"),
        f"[판정하지 않음] 사전 검사 {skipped}건",
        "[실패한 호출] " + (", ".join(f"{code} {count}" for code, count in errors.items()) or "없음"),
    ]
    return "\n".join(lines)


def _agreement(groups: Sequence[Sequence[Pair]]) -> str:
    filled = [group for group in groups if group]
    pairs = [pair for group in filled for pair in group]
    measures = (("가중 카파", weighted_kappa), ("일치율", exact_rate), ("not_observed 일치율", not_observed_rate))
    parts = []
    for name, measure in measures:
        value, interval = measure(pairs), bootstrap_interval(filled, measure)
        text = "계산 불가" if value is None else f"{value:.2f}"
        parts.append(f"{name} {text}" + (f" (95% {interval[0]:.2f}~{interval[1]:.2f})" if interval else ""))
    return f"판정 {len(pairs)}개: " + ", ".join(parts)


def _repeat_values(runs: Sequence[Mapping[str, str]]) -> list[float]:
    """두 번 이상 판정된 항목마다 일관성을 구한다."""
    by_key: dict[str, list[str]] = defaultdict(list)
    for run in runs:
        for key, value in run.items():
            by_key[key].append(value)
    return [consistency(values) for values in by_key.values() if len(values) > 1]


def _mean(values: Sequence[float]) -> str:
    return f"{sum(values) / len(values):.2f}" if values else "계산 불가"


def write_results(path: Path, results: Sequence[CaseResult]) -> None:
    """답변 원문 없이 판정만 남긴다."""
    with path.open("w", encoding="utf-8-sig", newline="") as file:
        writer = csv.writer(file)
        writer.writerow(["case_id", "criterion_id", "run", "llm", "rater1", "rater2", "agreed"])
        for item in results:
            for index, run in enumerate(item.runs, 1):
                for criterion_id, label in item.case.labels.items():
                    llm = run.get(criterion_id, "")
                    writer.writerow(
                        [item.case.case_id, criterion_id, index, llm, label.rater1, label.rater2, label.agreed]
                    )


async def _run(args: argparse.Namespace, cases: Sequence[ValidationCase], bundles: Mapping[InterviewType, Any]) -> None:
    app = create_app()
    async with app.router.lifespan_context(app):
        concurrency = max(1, app.state.settings.llm_max_concurrency // 2)
        results = await run_cases(Judge(app, bundles), cases, args.repeats, concurrency)
    print(report(results, bundles))
    if args.out:
        write_results(args.out, results)


def main(argv: Sequence[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="정답지로 LLM 판정을 검증한다")
    parser.add_argument("labels", type=Path)
    parser.add_argument("--repeats", type=int, default=5)
    parser.add_argument("--run", action="store_true", help="실제 LLM을 부른다(비용 발생)")
    parser.add_argument("--out", type=Path, help="판정 결과를 저장할 CSV")
    args = parser.parse_args(argv)
    if args.repeats < 1:
        parser.error("--repeats는 1 이상이어야 한다")
    bundles = {key[0]: bundle for key, bundle in load_bundles().items() if key[1] is CompanyType.PRIVATE}
    try:
        cases = read_cases(args.labels, bundles)
    except (OSError, ValueError) as exc:
        print(f"정답지를 읽지 못했다: {exc}", file=sys.stderr)
        return 1
    print(f"답변 {len(cases)}건 × {args.repeats}회 = LLM 판정 약 {len(cases) * args.repeats}회")
    if not args.run:
        print("실제로 판정하려면 --run을 붙인다.")
        return 0
    asyncio.run(_run(args, cases, bundles))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
