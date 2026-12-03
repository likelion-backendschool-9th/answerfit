"""docs/api-examples의 예시가 실제 서버 응답과 같은지 확인한다.

API를 바꿨으면 `UPDATE_API_EXAMPLES=1 uv run pytest tests/contract`로 다시 만들고 차이를 확인한다.
"""

import json
import os
import re
from collections.abc import Callable, Iterator
from pathlib import Path
from typing import Any, get_type_hints

import httpx2
import pytest
from fastapi.testclient import TestClient
from pydantic import BaseModel

import app.main as main_module
from app.api.v1 import speech
from app.api.v1.router import api_modules
from app.clients.audio_fetcher import AudioFetcher
from app.clients.azure_speech import AzureSpeechClient
from app.clients.embedding_client import EmbeddingClient
from app.clients.llm.base import LLMResult
from app.core.providers import EmbeddingProvider, EmbeddingSpec, LLMProvider
from app.rubrics.loader import DATA_DIR
from app.schemas.base import ErrorResponse
from tests.contract.cases import CASES, Case
from tests.fakes import INTERNAL_TOKEN, PROVIDER_MODELS, FakeLLMClient, make_settings

EMBEDDING = EmbeddingSpec(EmbeddingProvider.OPENAI, "<임베딩 모델 ID>")
EXAMPLES = Path(__file__).parents[2] / "docs" / "api-examples"
IS_UPDATE = os.environ.get("UPDATE_API_EXAMPLES") == "1"
AUDIO_TYPE = "video/webm;codecs=vp8,opus"
ENDPOINTS = {
    route.path.removeprefix("/"): route.endpoint  # pyright: ignore[reportAttributeAccessIssue]
    for module in api_modules()
    for route in module.router.routes
}


def handle(request: httpx2.Request) -> httpx2.Response:
    if request.method == "GET":
        return httpx2.Response(200, content=b"AUDIO")
    if "transcriptions" in request.url.path:
        text = "인덱스는 B+Tree로 정렬되어 조회가 빠릅니다."
        return httpx2.Response(200, json={"durationMilliseconds": 74200, "combinedPhrases": [{"text": text}]})
    if "tts" in str(request.url.host):
        return httpx2.Response(200, content=b"MP3")
    texts = json.loads(request.content)["input"]
    data = [{"object": "embedding", "index": index, "embedding": [0.6, 0.8]} for index in range(len(texts))]
    usage = {"prompt_tokens": 1, "total_tokens": 1}
    return httpx2.Response(200, json={"object": "list", "data": data, "model": EMBEDDING.model, "usage": usage})


def approved_rubrics(directory: Path) -> Path:
    """꼬리질문 예시를 보여 주려고 초안 템플릿을 확정한 것으로 둔다(실제로는 승인 전이다)."""
    for source in (DATA_DIR / "private").iterdir():
        data = json.loads(source.read_text(encoding="utf-8"))
        if source.name == "experience.json":
            data["_probe_templates"].update(data["_probe_templates"]["_draft"])
        target = directory / "private" / source.name
        target.parent.mkdir(exist_ok=True)
        target.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
    return directory


def _embedding_client(http_client: httpx2.AsyncClient) -> Callable[[str, str, float], EmbeddingClient]:
    return lambda key, model, timeout_s: EmbeddingClient(key, model, timeout_s, http_client)


def run_case(case: Case, rubric_dir: Path, monkeypatch: pytest.MonkeyPatch) -> dict[str, Any]:
    """외부 API만 가짜로 바꾸고 create_app의 조립을 그대로 쓴다."""
    http_client = httpx2.AsyncClient(transport=httpx2.MockTransport(handle), timeout=None)
    llm = FakeLLMClient(LLMResult(data, "<모델 ID>", 1200, 300, 1500) for data in case.llm)
    monkeypatch.setattr(main_module, "build_clients", lambda *_: {LLMProvider.OPENAI: llm})
    # 음성 클라이언트는 speech 모듈의 install이 만든다.
    monkeypatch.setattr(speech, "AudioFetcher", lambda _, *args: AudioFetcher(http_client, *args))
    monkeypatch.setattr(speech, "AzureSpeechClient", lambda _, *args: AzureSpeechClient(http_client, *args))
    monkeypatch.setattr(main_module, "EmbeddingClient", _embedding_client(http_client))
    client = TestClient(main_module.create_app(make_settings(), PROVIDER_MODELS, EMBEDDING, rubric_dir))
    headers = {"X-Internal-Token": INTERNAL_TOKEN}
    if case.audio is None:
        response = client.post(f"/internal/v1/{case.path}", json=case.request, headers=headers)
    else:
        headers["Content-Type"] = AUDIO_TYPE
        response = client.post(f"/internal/v1/{case.path}", params=case.request, content=case.audio, headers=headers)
    assert response.status_code == case.status, response.text
    assert llm.calls == len(case.llm)
    if response.headers["content-type"] == "audio/mpeg":
        assert response.headers["x-request-id"] == case.request["requestId"]
        return {"contentType": "audio/mpeg", "body": "<mp3 바이너리>"}
    body = response.json()
    if "usageSource" in body:
        body["usageSource"] = "example-ai-instance"
    if "bootId" in body:
        # 테스트 중 쌓인 로그와 실행마다 바뀌는 값을 고정 예시로 바꾼다.
        body["bootId"] = "example-boot-id"
        body["entries"] = [
            {
                "seq": 1,
                "at": "2026-12-03T07:40:18.393589Z",
                "level": "WARNING",
                "logger": "app.clients.azure_speech",
                "message": "azure_speech_error kind=STT_FAILED status=401 azureCode=-",
                "exception": None,
            }
        ]
    if body.get("llm"):
        # 프롬프트 문장만 바뀌었을 때 예시가 달라지지 않게 한다.
        body["llm"]["promptHash"] = "0123456789abcdef"
    return body


@pytest.fixture(scope="module")
def examples(tmp_path_factory: pytest.TempPathFactory) -> Iterator[dict[str, tuple[Case, dict[str, Any]]]]:
    rubric_dir = approved_rubrics(tmp_path_factory.mktemp("rubrics"))
    responses: dict[str, Any] = {}
    results: dict[str, tuple[Case, dict[str, Any]]] = {}
    for make_case in CASES:
        case = make_case(responses)
        with pytest.MonkeyPatch.context() as monkeypatch:
            responses[case.name] = run_case(case, rubric_dir, monkeypatch)
        results[case.name] = (case, responses[case.name])
    yield results


def document_of(case: Case, response: dict[str, Any]) -> str:
    data: dict[str, Any] = {"method": "POST", "path": f"/internal/v1/{case.path}", "request": case.request}
    if case.audio is not None:
        query = data.pop("request")
        data |= {"query": query, "contentType": AUDIO_TYPE, "body": "<녹음 파일 바이너리>"}
    data |= {"status": case.status, "response": response}
    return json.dumps(data, ensure_ascii=False, indent=2) + "\n"


def test_files_match_server(examples: dict[str, tuple[Case, dict[str, Any]]]) -> None:
    expected = {f"{name}.json": document_of(*result) for name, result in examples.items()}
    if IS_UPDATE:
        for name, text in expected.items():
            path = EXAMPLES / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding="utf-8", newline="\n")
    actual = {
        path.relative_to(EXAMPLES).as_posix(): path.read_text(encoding="utf-8") for path in EXAMPLES.rglob("*.json")
    }
    assert actual == expected


def test_every_endpoint_has_an_example(examples: dict[str, tuple[Case, dict[str, Any]]]) -> None:
    assert {case.path for case, _ in examples.values() if case.status == 200} == set(ENDPOINTS)


def dump(model: type[BaseModel], data: dict[str, Any]) -> dict[str, Any]:
    return model.model_validate(data).model_dump(mode="json", by_alias=True, exclude_unset=True)


def test_examples_have_only_schema_fields(examples: dict[str, tuple[Case, dict[str, Any]]]) -> None:
    for name, (case, response) in examples.items():
        hints = get_type_hints(ENDPOINTS[case.path])
        if case.status == 200 and case.audio is None:
            assert dump(hints["body"], case.request) == case.request, name
        if case.status != 200:
            assert dump(ErrorResponse, response) == response, name
        elif "contentType" not in response:
            assert dump(hints["return"], response) == response, name


def keys(value: Any) -> Iterator[str]:
    if isinstance(value, dict):
        for key, child in value.items():
            yield key
            yield from keys(child)
    elif isinstance(value, list):
        for child in value:
            yield from keys(child)


def test_keys_are_camel_case(examples: dict[str, tuple[Case, dict[str, Any]]]) -> None:
    for name, (case, response) in examples.items():
        for key in (*keys(case.request), *keys(response)):
            assert re.fullmatch(r"[a-z][a-zA-Z0-9]*", key), f"{name}: {key}"


def test_request_id_is_returned(examples: dict[str, tuple[Case, dict[str, Any]]]) -> None:
    for name, (case, response) in examples.items():
        if "requestId" in case.request and "contentType" not in response:
            assert response["requestId"] == case.request["requestId"], name


def test_readme_links_every_example() -> None:
    linked = set(re.findall(r"\(([\w/-]+\.json)\)", (EXAMPLES / "README.md").read_text(encoding="utf-8")))
    assert linked == {path.relative_to(EXAMPLES).as_posix() for path in EXAMPLES.rglob("*.json")}
