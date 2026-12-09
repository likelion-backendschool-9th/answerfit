"""실제 LLM 없이 정답지 읽기부터 보고서까지 확인한다."""

import asyncio
import csv
from collections.abc import Sequence
from pathlib import Path
from typing import Any

import pytest

import app.main as main_module
from app.clients.llm.base import LLMResult, status_error
from app.core.providers import LLMProvider
from app.enums import CompanyType, InterviewType
from app.main import create_app
from app.prompts.blocks import DELIVERY_KEYS
from app.rubrics.loader import load_bundles
from scripts import validate
from scripts.validate import CaseResult, Judge, grades, read_cases, report, run_cases, write_results
from tests.fakes import EMBEDDING, PROVIDER_MODELS, FakeLLMClient, make_settings

BUNDLES = {key[0]: bundle for key, bundle in load_bundles().items() if key[1] is CompanyType.PRIVATE}
COLUMNS = [
    "case_id",
    "interview_type",
    "question",
    "answer",
    "category",
    "model_answer",
    "keywords",
    "criterion_id",
    "rater1",
    "rater2",
    "agreed",
]
ANSWER = "p95가 3초까지 늘어서 슬로우 쿼리 로그를 확인했고 N+1이 원인이었습니다"


def row(case_id: str, criterion_id: str, *levels: str, **change: str) -> dict[str, str]:
    rater1, rater2, agreed = levels or ("full", "full", "full")
    return {
        "case_id": case_id,
        "interview_type": "EXPERIENCE",
        "question": "문제를 해결한 경험을 말씀해 주세요.",
        "answer": ANSWER,
        "criterion_id": criterion_id,
        "rater1": rater1,
        "rater2": rater2,
        "agreed": agreed,
        **change,
    }


def write(path: Path, rows: Sequence[dict[str, str]], columns: Sequence[str] = COLUMNS) -> Path:
    with path.open("w", encoding="utf-8-sig", newline="") as file:
        writer = csv.DictWriter(file, columns, restval="", extrasaction="ignore")
        writer.writeheader()
        writer.writerows(rows)
    return path


def data(**observed: str) -> dict[str, Any]:
    ids = BUNDLES[InterviewType.EXPERIENCE].task.job_competencies[1].criterion_ids
    return {
        "off_topic_reasoning": "",
        "off_topic": False,
        "criteria": {
            item: {
                "evidence": "p95가 3초까지 늘어서",
                "reasoning": "",
                "basis": "ACTUAL",
                "observed": observed.get(item.replace("-", "_"), "not_observed"),
            }
            for item in ids
        },
        "delivery": {key: {"evidence": "", "reasoning": "", "level": "중"} for key in DELIVERY_KEYS.values()},
        "blind_violations": [],
        "feedback": {
            "summary": "",
            "strengths": [],
            "improvements": [],
            "question_intent": "",
            "better_answer_direction": "",
            "study_keywords": [],
            "not_verified": [],
        },
    }


def judge_with(monkeypatch: pytest.MonkeyPatch, outcomes: Sequence[dict[str, Any] | Exception]) -> Judge:
    llm = FakeLLMClient(
        LLMResult(item, "actual-model", 1, 1, 1) if isinstance(item, dict) else item for item in outcomes
    )
    monkeypatch.setattr(main_module, "build_clients", lambda *_: {LLMProvider.OPENAI: llm})
    return Judge(create_app(make_settings(), PROVIDER_MODELS, EMBEDDING), BUNDLES)


def run(judge: Judge, cases: Sequence[Any], repeats: int = 1) -> list[CaseResult]:
    return asyncio.run(run_cases(judge, cases, repeats, 1))


def test_rows_of_one_case_are_grouped_and_may_be_blank(tmp_path: Path) -> None:
    path = write(
        tmp_path / "labels.csv",
        [
            row("E1", "U2-C1"),
            row("E1", "U2-C2", "full", "", "", interview_type="", question="", answer=""),
            row("E2", "U1-C1"),
        ],
    )
    cases = read_cases(path, BUNDLES)
    assert [(case.case_id, list(case.labels)) for case in cases] == [("E1", ["U2-C1", "U2-C2"]), ("E2", ["U1-C1"])]
    assert cases[0].fields["answer"] == ANSWER


@pytest.mark.parametrize(
    ("rows", "message"),
    [
        ([], "판정할 답변이 없음"),
        ([row("", "U2-C1")], "2번째 줄: case_id"),
        ([row("E1", "U2-C1", interview_type="PT")], "interview_type"),
        ([row("E1", "U2-C1", answer="")], "answer"),
        ([row("E1", "U9-C1")], "평가 기준에 없는 준거"),
        ([row("E1", "U2-C1"), row("E1", "U2-C1")], "3번째 줄: 준거가 중복됨"),
        ([row("E1", "U2-C1", "great", "full", "full")], "판정 값이 잘못됨"),
        ([row("C1", "U1-C1", interview_type="CS")], "model_answer"),
    ],
)
def test_bad_rows_are_reported_with_line(tmp_path: Path, rows: list[dict[str, str]], message: str) -> None:
    with pytest.raises(ValueError, match=message):
        read_cases(write(tmp_path / "labels.csv", rows), BUNDLES)


def test_missing_column(tmp_path: Path) -> None:
    path = write(tmp_path / "labels.csv", [row("E1", "U2-C1")], [name for name in COLUMNS if name != "agreed"])
    with pytest.raises(ValueError, match="agreed"):
        read_cases(path, BUNDLES)


def test_experience_case_to_report(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> None:
    rows = [
        row("E1", "U2-C1", "full", "full", "full"),
        row("E1", "U2-C2", "mostly", "partial", "partial"),
        row("E1", "U2-C3", "not_observed", "not_observed", "not_observed"),
    ]
    cases = read_cases(write(tmp_path / "labels.csv", rows), BUNDLES)
    first, second = data(U2_C1="full", U2_C2="mostly"), data(U2_C1="full", U2_C2="partial")
    results = run(judge_with(monkeypatch, [first, second]), cases, repeats=2)
    assert results[0].runs[0]["U2-C2"] == "mostly"
    text = report(results, BUNDLES)
    assert "EXPERIENCE: 답변 1건" in text
    assert "[사람끼리] 판정 3개" in text and "일치율 0.67" in text
    assert "not_observed 일치율 1.00" in text
    # 준거 5개 중 하나만 두 판정이 다르다: (1 + 0.5 + 1 + 1 + 1) / 5
    assert "관찰 수준 0.90, 등급 0.50" in text
    assert "탁월 1" in text
    assert ANSWER not in text


def test_failed_calls_are_reported(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> None:
    cases = read_cases(write(tmp_path / "labels.csv", [row("E1", "U2-C1")]), BUNDLES)
    results = run(judge_with(monkeypatch, [status_error(400), data(U2_C1="full")]), cases, repeats=2)
    assert (len(results[0].runs), results[0].errors) == (1, ["LLM_UPSTREAM_ERROR"])
    assert "[실패한 호출] LLM_UPSTREAM_ERROR 1" in report(results, BUNDLES)


def test_all_calls_failed(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> None:
    cases = read_cases(write(tmp_path / "labels.csv", [row("E1", "U2-C1")]), BUNDLES)
    text = report(run(judge_with(monkeypatch, [status_error(400)]), cases), BUNDLES)
    assert "[LLM-합의값] 판정 0개: 가중 카파 계산 불가" in text


def test_evasive_answer_is_not_judged(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> None:
    cases = read_cases(write(tmp_path / "labels.csv", [row("E1", "U2-C1", answer="잘 모르겠습니다")]), BUNDLES)
    results = run(judge_with(monkeypatch, []), cases)
    assert results[0].runs == [{}]
    assert "[판정하지 않음] 사전 검사 1건" in report(results, BUNDLES)


def test_cs_case(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> None:
    answer = "인덱스는 B+Tree로 정렬되어 조회가 빠르고 대신 쓰기 비용이 늘어납니다"
    cs_row = row(
        "C1",
        "U2-C1",
        "mostly",
        "mostly",
        "mostly",
        interview_type="CS",
        answer=answer,
        category="데이터베이스",
        model_answer="모범답안",
        keywords="B+Tree; 정렬;카디널리티",
    )
    cases = read_cases(write(tmp_path / "labels.csv", [cs_row]), BUNDLES)
    item = {"evidence": "B+Tree로", "reasoning": "", "observed": "mostly"}
    cs_data = {
        "off_topic_reasoning": "",
        "off_topic": False,
        "keyword_check": {
            "K1": {"evidence": "B+Tree로", "matched": True},
            "K2": {"evidence": "정렬되어", "matched": True},
            "K3": {"evidence": "", "matched": False},
        },
        "criteria": {name: item for name in ("U1-C1", "U3-C1", "U3-C2", "U4-C1")},
        "misconceptions": [],
        "delivery": {key: {"evidence": "", "reasoning": "", "level": "중"} for key in DELIVERY_KEYS.values()},
        "follow_up_drafts": {"deepen": "질문?", "supplement": "질문?"},
    }
    judge = judge_with(monkeypatch, [cs_data])

    async def no_similarity(*_: object) -> None:
        return None

    monkeypatch.setattr("app.services.cs.similarity.SimilarityService.compare", no_similarity)
    results = run(judge, cases)
    assert results[0].runs[0]["U2-C1"] == "mostly"
    assert "CS: 답변 1건" in report(results, BUNDLES)


def test_grades_skip_unmeasured_units() -> None:
    bundle = BUNDLES[InterviewType.EXPERIENCE]
    assert grades({"U2-C1": "full", "U2-C2": "full", "U1-C1": "not_observed"}, bundle) == {"U2": "탁월"}


def test_results_file_has_no_answer(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> None:
    cases = read_cases(write(tmp_path / "labels.csv", [row("E1", "U2-C1")]), BUNDLES)
    out = tmp_path / "out.csv"
    write_results(out, run(judge_with(monkeypatch, [data(U2_C1="full")]), cases))
    text = out.read_text(encoding="utf-8-sig")
    assert "E1,U2-C1,1,full,full,full,full" in text
    assert ANSWER not in text


def test_without_run_flag_nothing_is_called(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch, capsys: pytest.CaptureFixture[str]
) -> None:
    def fail(*_: object) -> None:
        raise AssertionError("LLM을 부르면 안 된다")

    monkeypatch.setattr(validate, "create_app", fail)
    path = write(tmp_path / "labels.csv", [row("E1", "U2-C1")])
    assert validate.main([str(path)]) == 0
    assert "약 5회" in capsys.readouterr().out
    assert validate.main([str(tmp_path / "없음.csv")]) == 1
