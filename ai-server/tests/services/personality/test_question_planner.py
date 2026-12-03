from typing import Any
from uuid import uuid4

import httpx2
import pytest
from fastapi.testclient import TestClient

from app.main import create_app
from tests.fakes import EMBEDDING, INTERNAL_TOKEN, PROVIDER_MODELS, make_settings

REQUEST_ID = "0b0f7f0e-6a3c-4f5e-9d0e-0c8a0f5b1a11"
UNITS = ("U1", "U2", "U3", "U4")
BANK = [
    {"bankQuestionId": 300 + index, "unitId": UNITS[index % 4], "text": f"질문 {index}", "hint": f"힌트 {index}"}
    for index in range(12)
]
VALUES = [
    {"coreValueId": 41, "name": "고객 집착", "sourceQuote": "우리는 고객에서 출발합니다"},
    {"coreValueId": None, "name": "주인 의식", "sourceQuote": ""},
    {"coreValueId": 43, "name": "협력"},
]


def post(token: str = INTERNAL_TOKEN, **change: Any) -> httpx2.Response:
    body = {
        "requestId": REQUEST_ID,
        "companyType": "PRIVATE",
        "questionCount": 5,
        "bankCandidates": BANK,
        "coreValues": VALUES,
        "excludedBankQuestionIds": [],
        **change,
    }
    client = TestClient(create_app(make_settings(), PROVIDER_MODELS, EMBEDDING))
    return client.post("/internal/v1/personality/question-sets", json=body, headers={"X-Internal-Token": token})


def ok(**change: Any) -> dict[str, Any]:
    response = post(**change)
    assert response.status_code == 200, response.text
    return response.json()


def by_source(body: dict[str, Any], source: str) -> list[dict[str, Any]]:
    return [question for question in body["questions"] if question["source"] == source]


def units_of(questions: list[dict[str, Any]]) -> list[str]:
    return [question["targetUnitIds"][0] for question in questions]


def test_bank_then_values() -> None:
    body = ok()
    assert [question["order"] for question in body["questions"]] == [1, 2, 3, 4, 5]
    assert [question["source"] for question in body["questions"]] == ["BANK"] * 3 + ["GENERATED"] * 2
    assert units_of(by_source(body, "BANK")) == ["U1", "U2", "U3"]
    first, value = body["questions"][0], body["questions"][3]
    bank = next(item for item in BANK if item["bankQuestionId"] == first["bankQuestionId"])
    assert (first["text"], first["hint"], first["coreValueId"]) == (bank["text"], bank["hint"], None)
    assert first["targetCriteriaIds"] == ["U1-C1", "U1-C2", "U1-C3"]
    assert first["intent"].startswith("협업과 갈등 조정: ")
    assert value["text"] == "저희가 중요하게 여기는 가치 중 고객 집착에 맞게 행동했던 경험을 말씀해 주세요."
    assert (value["bankQuestionId"], value["coreValueId"], value["hint"]) == (None, 41, None)
    assert value["targetCriteriaIds"] == ["U5-C1", "U5-C2"]
    assert body["questions"][4]["coreValueId"] is None
    assert body["coverage"] == {"plannedUnits": ["U1", "U2", "U3", "U5"], "unmeasurableUnits": []}


def test_no_values_leaves_u5_unmeasurable() -> None:
    body = ok(coreValues=[])
    assert by_source(body, "GENERATED") == []
    assert body["coverage"] == {"plannedUnits": ["U1", "U2", "U3", "U4"], "unmeasurableUnits": ["U5"]}


@pytest.mark.parametrize(
    ("count", "values", "expected"),
    [(3, VALUES, 1), (4, VALUES, 1), (5, VALUES, 2), (8, VALUES, 2), (8, VALUES[:1], 1)],
)
def test_value_question_count(count: int, values: list[dict[str, Any]], expected: int) -> None:
    body = ok(questionCount=count, coreValues=values)
    assert len(by_source(body, "GENERATED")) == expected
    assert len(body["questions"]) == count


def test_same_value_name_is_used_once() -> None:
    body = ok(questionCount=8, coreValues=[{"name": "고객 집착"}, {"name": "고객집착"}])
    assert len(by_source(body, "GENERATED")) == 1


def test_units_repeat_only_after_all_are_used() -> None:
    body = ok(questionCount=8)
    bank = by_source(body, "BANK")
    assert units_of(bank) == ["U1", "U2", "U3", "U4", "U1", "U2"]
    assert len({question["bankQuestionId"] for question in bank}) == 6


def test_unit_without_candidates_is_skipped() -> None:
    body = ok(coreValues=[], bankCandidates=[item for item in BANK if item["unitId"] != "U2"])
    assert units_of(body["questions"]) == ["U1", "U3", "U4", "U1", "U3"]


def test_same_request_id_gives_same_result_in_any_input_order() -> None:
    assert ok()["questions"] == ok(bankCandidates=BANK[::-1])["questions"]


def test_other_request_ids_vary() -> None:
    picked = {ok(requestId=str(uuid4()))["questions"][0]["bankQuestionId"] for _ in range(12)}
    assert len(picked) > 1


def test_excluded_questions_are_avoided() -> None:
    excluded = [item["bankQuestionId"] for item in BANK[:4]]
    body = ok(excludedBankQuestionIds=excluded)
    assert not {question["bankQuestionId"] for question in body["questions"]} & set(excluded)


def test_exclusion_is_ignored_when_short() -> None:
    body = ok(excludedBankQuestionIds=[item["bankQuestionId"] for item in BANK])
    assert len(body["questions"]) == 5


def test_unseen_questions_are_used_before_seen_ones() -> None:
    excluded = [item["bankQuestionId"] for item in BANK[:10]]
    body = ok(coreValues=[], excludedBankQuestionIds=excluded)
    picked = [question["bankQuestionId"] for question in body["questions"]]
    assert len(picked) == 5
    assert {310, 311} <= set(picked)


def test_short_bank_is_422() -> None:
    response = post(coreValues=[], bankCandidates=BANK[:4])
    assert (response.status_code, response.json()["code"]) == (422, "QUESTION_GENERATION_FAILED")


@pytest.mark.parametrize(
    "change",
    [
        {"questionCount": 2},
        {"questionCount": 9},
        {"bankCandidates": []},
        {"bankCandidates": [*BANK, BANK[0]]},
        {"bankCandidates": [*BANK, {"bankQuestionId": 1, "unitId": "U5", "text": "질문"}]},
        {"bankCandidates": [*BANK, {"bankQuestionId": 1, "unitId": "U9", "text": "질문"}]},
        {"coreValues": [{"name": " "}]},
    ],
)
def test_invalid_request(change: dict[str, Any]) -> None:
    response = post(**change)
    assert (response.status_code, response.json()["code"]) == (400, "INVALID_INPUT")


def test_public_track_uses_private_rubric() -> None:
    """공기업 인성 기준이 없어 사기업 기준으로 진행·평가한다."""
    assert post(companyType="PUBLIC").status_code == 200


def test_needs_internal_token() -> None:
    assert post(token="wrong").status_code == 401
