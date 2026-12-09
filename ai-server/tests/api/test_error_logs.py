"""관리자 오류 로그: 경고 이상만 모으고, 예외 메시지(원문이 섞일 수 있음)는 싣지 않는다."""

import logging

from fastapi.testclient import TestClient

from app.core.logging import ErrorLogBuffer, error_logs
from app.main import create_app
from tests.fakes import EMBEDDING, INTERNAL_TOKEN, PROVIDER_MODELS, make_settings

HEADERS = {"X-Internal-Token": INTERNAL_TOKEN}
REQUEST_ID = "0b0f7f0e-6a3c-4f5e-9d0e-0c8a0f5b1a11"


def capture(buffer: ErrorLogBuffer, name: str) -> logging.Logger:
    """루트로 전파하지 않는 로거에 붙여 다른 테스트의 로그와 섞이지 않게 한다."""
    logger = logging.getLogger(name)
    logger.addHandler(buffer)
    logger.propagate = False
    return logger


def test_keeps_warnings_and_errors_only_and_drops_oldest() -> None:
    buffer = ErrorLogBuffer(capacity=2)
    logger = capture(buffer, "buffer_only.levels")
    logger.setLevel(logging.INFO)
    logger.info("정보는 모으지 않는다")
    logger.warning("첫 경고 %s", 1)
    logger.error("오류")
    logger.warning("셋째")

    entries = buffer.after(0)
    assert [(entry.seq, entry.level, entry.message) for entry in entries] == [
        (2, "ERROR", "오류"),
        (3, "WARNING", "셋째"),
    ]
    assert [entry.seq for entry in buffer.after(2)] == [3]


def test_exception_keeps_type_and_frames_without_message() -> None:
    buffer = ErrorLogBuffer()
    logger = capture(buffer, "buffer_only.exception")
    try:
        answer = "지원자 답변 원문"
        raise ValueError(answer)
    except ValueError:
        logger.exception("처리 실패")

    exception = buffer.after(0)[0].exception
    assert exception is not None
    assert exception.startswith("builtins.ValueError\n") and "test_error_logs.py" in exception
    assert "지원자 답변 원문" not in exception


def test_api_returns_entries_after_seq_and_all_when_boot_differs() -> None:
    client = TestClient(create_app(make_settings(), PROVIDER_MODELS, EMBEDDING))
    logging.getLogger("app.test_error_logs_api").warning("api 경고")
    last = error_logs.after(0)[-1].seq

    def fetch(boot_id: str, after: int) -> dict:
        request = {"requestId": REQUEST_ID, "bootId": boot_id, "after": after}
        return client.post("/internal/v1/error-logs", json=request, headers=HEADERS).json()

    body = fetch(error_logs.boot_id, last - 1)
    assert (body["requestId"], body["bootId"]) == (REQUEST_ID, error_logs.boot_id)
    assert [(item["seq"], item["level"], item["message"]) for item in body["entries"]] == [
        (last, "WARNING", "api 경고")
    ]
    assert set(body["entries"][0]) == {"seq", "at", "level", "logger", "message", "exception"}

    assert last in [item["seq"] for item in fetch("old", last)["entries"]]
    assert client.post("/internal/v1/error-logs", json={"requestId": REQUEST_ID}).status_code == 401
