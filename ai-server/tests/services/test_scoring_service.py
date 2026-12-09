from typing import Any

import httpx2
import pytest
from fastapi.testclient import TestClient

from app.enums import CompanyType, InterviewType
from app.main import create_app
from app.rubrics.loader import load_bundles
from tests.fakes import EMBEDDING, INTERNAL_TOKEN, PROVIDER_MODELS, make_settings

REQUEST_ID = "0b0f7f0e-6a3c-4f5e-9d0e-0c8a0f5b1a11"
VERSION = load_bundles()[InterviewType.EXPERIENCE, CompanyType.PRIVATE].version


def thread(
    question_id: int, points: dict[str, float | None], basic: float | None, total: float | None, **change: Any
) -> dict[str, Any]:
    return {
        "mainQuestionId": question_id,
        "status": "NOT_ASSESSABLE" if total is None else "DONE",
        "zeroReason": None,
        "units": [{"unitId": unit, "points": value} for unit, value in points.items()],
        "basicScore": basic,
        "totalScore": total,
        **change,
    }


ANSWERED = thread(101, {"U2": 75.0}, 70.0, 74.25)
EVASIVE = thread(102, {"U1": 0}, 0, 0, zeroReason="EVASIVE")
UNMEASURED = thread(103, {}, None, None)


def post(threads: list[dict[str, Any]], token: str = INTERNAL_TOKEN, **change: Any) -> httpx2.Response:
    body = {
        "requestId": REQUEST_ID,
        "companyType": "PRIVATE",
        "interviewType": "EXPERIENCE",
        "rubricVersion": VERSION,
        "threads": threads,
        **change,
    }
    client = TestClient(create_app(make_settings(), PROVIDER_MODELS, EMBEDDING))
    return client.post("/internal/v1/section-scores", json=body, headers={"X-Internal-Token": token})


def test_plan_example() -> None:
    response = post([ANSWERED, EVASIVE, UNMEASURED])
    assert response.status_code == 200
    assert response.json() == {
        "requestId": REQUEST_ID,
        "status": "DONE",
        "sectionTotal": 40.02,
        "sectionJob": 40.91,
        "sectionBasic": 35.0,
        "partial": False,
        "avgAnswerScore": 37.13,
        "units": [
            {"unitId": "U1", "points": 0.0, "threadCount": 1},
            {"unitId": "U2", "points": 75.0, "threadCount": 1},
        ],
        "coverage": {"measuredUnits": ["U1", "U2"], "unmeasuredUnits": ["U3", "U4", "U5"]},
    }


def test_all_unmeasured_is_not_assessable() -> None:
    body = post([UNMEASURED]).json()
    assert body["status"] == "NOT_ASSESSABLE"
    assert (body["sectionTotal"], body["sectionJob"], body["sectionBasic"], body["avgAnswerScore"]) == (None,) * 4
    assert body["units"] == []
    assert body["coverage"]["measuredUnits"] == []


def test_unit_without_points_is_left_out() -> None:
    body = post([thread(101, {"U1": None, "U2": 75.0}, None, 75.0)]).json()
    assert (body["sectionJob"], body["sectionTotal"], body["partial"]) == (75.0, 75.0, True)
    assert body["coverage"]["measuredUnits"] == ["U2"]


@pytest.mark.parametrize(
    "threads",
    [
        [],
        [{**ANSWERED, "status": "FAILED"}],
        [ANSWERED, ANSWERED],
        [thread(101, {"U9": 75.0}, 70.0, 74.25)],
        [thread(101, {"U2": 101}, 70.0, 74.25)],
        [thread(101, {"U2": -1}, 70.0, 74.25)],
        [{**ANSWERED, "totalScore": None}],
        [{**ANSWERED, "status": "NOT_ASSESSABLE"}],
        [{**UNMEASURED, "status": "DONE"}],
        [thread(101, {}, 70.0, 74.25)],
        [{**ANSWERED, "zeroReason": "LAZY"}],
    ],
)
def test_invalid_threads(threads: list[dict[str, Any]]) -> None:
    response = post(threads)
    assert (response.status_code, response.json()["code"]) == (400, "INVALID_INPUT")


def test_other_rubric_version_is_rejected() -> None:
    response = post([ANSWERED], rubricVersion="private-v3/private-experience-v3")
    assert (response.status_code, response.json()["code"]) == (400, "INVALID_INPUT")


def test_public_pt_section_counts_only_the_units_its_task_has() -> None:
    """공기업 PT 과제는 능력단위가 하나뿐일 수 있다. 없는 U2는 측정되지 않은 단위로 빠진다."""
    version = load_bundles()[InterviewType.PT, CompanyType.PUBLIC].version
    one_unit = thread(301, {"U1": 90.0}, 100.0, 92.0)
    response = post([one_unit], companyType="PUBLIC", interviewType="PT", rubricVersion=version)
    assert response.status_code == 200
    body = response.json()
    assert (body["sectionTotal"], body["sectionJob"], body["sectionBasic"]) == (92.0, 90.0, 100.0)
    assert body["coverage"] == {"measuredUnits": ["U1"], "unmeasuredUnits": ["U2"]}


def test_public_pt_judged_as_opinion_is_scored_with_the_opinion_rubric() -> None:
    """공기업 PT도 기사 견해 발표라 사기업 PT 기준으로 판정된다. 판정한 기준의 버전으로 섹션 점수를 낸다."""
    version = load_bundles()[InterviewType.PT, CompanyType.PRIVATE].version
    opinion = thread(401, {"U1": 80.0, "U2": 70.0, "U3": 60.0, "U4": 90.0}, None, 72.0)
    response = post([opinion], companyType="PUBLIC", interviewType="PT", rubricVersion=version)
    assert response.status_code == 200, response.text
    assert response.json()["coverage"]["unmeasuredUnits"] == []


def test_needs_internal_token() -> None:
    assert post([ANSWERED], token="wrong").status_code == 401
