import pytest
from fastapi import APIRouter
from fastapi.testclient import TestClient

from app.api.v1 import router as v1
from app.core.errors import AppError, ErrorCode
from app.main import create_app
from app.schemas.base import CamelModel
from tests.fakes import EMBEDDING, INTERNAL_TOKEN, TASK_MODELS, make_settings

HEADERS = {"X-Internal-Token": INTERNAL_TOKEN}


class ProbeRequest(CamelModel):
    request_id: str
    question_count: int


@pytest.fixture
def client() -> TestClient:
    probe = APIRouter()

    @probe.post("/probes")
    async def run_probe(body: ProbeRequest) -> dict[str, int]:
        if body.question_count < 0:
            raise AppError(ErrorCode.TRACK_NOT_SUPPORTED, "지원하지 않는 트랙이다")
        return {"questionCount": body.question_count}

    app = create_app(make_settings(), TASK_MODELS, EMBEDDING)
    app.include_router(probe, prefix=v1.router.prefix, dependencies=v1.router.dependencies)
    return TestClient(app)


def post(client: TestClient, json: object, headers: dict[str, str] = HEADERS):
    return client.post("/internal/v1/probes", json=json, headers=headers)


def test_health_needs_no_token(client: TestClient) -> None:
    response = client.get("/internal/v1/health")
    assert (response.status_code, response.json()) == (200, {"status": "UP", "configLoaded": True})


@pytest.mark.parametrize("headers", [{}, {"X-Internal-Token": ""}, {"X-Internal-Token": "wrong"}])
def test_request_without_internal_token_is_401(client: TestClient, headers: dict[str, str]) -> None:
    response = post(client, {"requestId": "req-1", "questionCount": 1}, headers)
    assert response.status_code == 401
    assert response.json()["code"] == "UNAUTHORIZED_INTERNAL"
    assert response.json()["requestId"] == "req-1"


def test_valid_token_passes(client: TestClient) -> None:
    response = post(client, {"requestId": "req-1", "questionCount": 1})
    assert (response.status_code, response.json()) == (200, {"questionCount": 1})


def test_app_error_body(client: TestClient) -> None:
    response = post(client, {"requestId": "req-1", "questionCount": -1})
    assert response.status_code == 422
    assert response.json() == {
        "code": "TRACK_NOT_SUPPORTED",
        "message": "지원하지 않는 트랙이다",
        "requestId": "req-1",
    }


def test_validation_error_hides_input(client: TestClient) -> None:
    response = post(client, {"requestId": "req-1", "questionCount": "지원자 답변"})
    assert response.status_code == 400
    assert response.json()["code"] == "INVALID_INPUT"
    assert response.json()["requestId"] == "req-1"
    assert "questionCount" in response.json()["message"]
    assert "지원자 답변" not in response.text


def test_malformed_body_is_400(client: TestClient) -> None:
    headers = {**HEADERS, "Content-Type": "application/json"}
    response = client.post("/internal/v1/probes", content="{", headers=headers)
    assert (response.status_code, response.json()["requestId"]) == (400, None)
