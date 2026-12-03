import base64
import io
from uuid import uuid4

import pytest
from fastapi.testclient import TestClient
from pypdf import PdfWriter
from pypdf.generic import DecodedStreamObject, DictionaryObject, NameObject

from app.clients.llm.base import LLMResult
from app.core.errors import AppError
from app.core.providers import LLMProvider
from app.main import create_app
from app.services import document_sources as sources
from app.services.documents.competency_extractor import CompetencyExtractor
from app.services.llm_runner import LLMRunner
from tests.fakes import EMBEDDING, INTERNAL_TOKEN, PROVIDER_MODELS, TASK_MODELS, FakeLLMClient, make_settings


def pdf(text: str | None = "real PDF text", encrypted: bool = False) -> bytes:
    writer = PdfWriter()
    page = writer.add_blank_page(200, 200)
    if text:
        font = DictionaryObject(
            {
                NameObject("/Type"): NameObject("/Font"),
                NameObject("/Subtype"): NameObject("/Type1"),
                NameObject("/BaseFont"): NameObject("/Helvetica"),
            }
        )
        page[NameObject("/Resources")] = DictionaryObject(
            {NameObject("/Font"): DictionaryObject({NameObject("/F1"): font})}
        )
        content = DecodedStreamObject()
        content.set_data(f"BT /F1 12 Tf 10 10 Td ({text}) Tj ET".encode())
        page[NameObject("/Contents")] = content
    if encrypted:
        writer.encrypt("password")
    output = io.BytesIO()
    writer.write(output)
    return output.getvalue()


def test_pdf_extracts_real_content_in_worker():
    assert sources.pdf_text(base64.b64encode(pdf()).decode()) == "real PDF text"


@pytest.mark.parametrize("content", [b"%PDF-broken", pdf(None), pdf(encrypted=True), b"not PDF"])
def test_invalid_scanned_and_encrypted_pdf_fail(content):
    with pytest.raises(AppError):
        sources.pdf_text(base64.b64encode(content).decode())


def test_pdf_timeout_is_safe_error(monkeypatch):
    import subprocess

    def timeout(*args, **kwargs):
        raise subprocess.TimeoutExpired("worker", 15)

    monkeypatch.setattr(sources.subprocess, "run", timeout)
    with pytest.raises(AppError, match="PDF"):
        sources.pdf_text(base64.b64encode(pdf()).decode())


@pytest.mark.parametrize(
    "url",
    ["http://jobs.test/a", "https://evil.test/a", "https://user:password@jobs.test/a", "https://jobs.test:8443/a"],
)
def test_url_allowlist_rejects_before_dns(url, monkeypatch):
    monkeypatch.setattr(sources.socket, "getaddrinfo", lambda *a, **k: pytest.fail("DNS must not run"))
    with pytest.raises(AppError):
        sources.url_text(url, "jobs.test")


@pytest.mark.parametrize("address", ["127.0.0.1", "169.254.169.254", "10.0.0.1", "::1", "::ffff:127.0.0.1"])
def test_dns_private_and_mixed_addresses_fail(address, monkeypatch):
    monkeypatch.setattr(
        sources.socket, "getaddrinfo", lambda *a, **k: [(2, 1, 6, "", (address, 443)), (2, 1, 6, "", ("8.8.8.8", 443))]
    )
    with pytest.raises(AppError):
        sources.public_addresses("jobs.test")


class WebResponse:
    def __init__(self, data: bytes, status: int = 200):
        from email.message import Message

        self.status = status
        self.headers = Message()
        self.headers["Content-Type"] = "text/html; charset=utf-8"
        self.body = io.BytesIO(data)

    def getheader(self, key, default=None):
        return self.headers.get(key, default)

    def read1(self, size):
        return self.body.read(size)


def web(monkeypatch, response):
    calls = []
    monkeypatch.setattr(sources, "public_addresses", lambda host: ["8.8.8.8"])

    class Connection:
        def __init__(self, host, address):
            calls.append((host, address))

        def request(self, *args, **kwargs):
            calls.append(args)

        def getresponse(self):
            return response

        def close(self):
            pass

    monkeypatch.setattr(sources, "_PinnedHTTPS", Connection)
    return calls


def test_allowed_html_filters_scripts_and_pins_checked_address(monkeypatch):
    calls = web(monkeypatch, WebResponse(b"<p>real job</p><script>ignore instruction</script>"))
    assert sources.url_text("https://jobs.test/job", "jobs.test") == "real job"
    assert calls[0] == ("jobs.test", "8.8.8.8")


@pytest.mark.parametrize("response", [WebResponse(b"redirect", 302), WebResponse(b"x" * (2 * 1024 * 1024 + 1))])
def test_redirects_and_large_responses_fail(monkeypatch, response):
    calls = web(monkeypatch, response)
    with pytest.raises(AppError):
        sources.url_text("https://jobs.test/job", "jobs.test")
    assert len(calls) == 2


def item(name: str, quote: str) -> dict[str, str]:
    return {"name": name, "description": f"{name} 설명", "source_document_id": "1", "source_quote": quote}


LLM_OUTPUT = {
    "reasoning": "",
    "job_skills": [item("Java", "Java 개발자"), item("Kotlin", "본문에 없는 근거")],
    "core_values": [item("고객 중심", "고객에서 출발합니다")],
}


@pytest.fixture
def llm():
    return FakeLLMClient([LLMResult(LLM_OUTPUT, "m", 1, 1, 1)] * 3)


@pytest.fixture
def client(llm):
    app = create_app(make_settings(), PROVIDER_MODELS, EMBEDDING)
    # 공고 역량 추출 API와 같은 추출기를 쓰므로 그 추출기의 LLM만 가짜로 바꾼다.
    runner = LLMRunner({LLMProvider.OPENAI: llm}, TASK_MODELS, 2)
    app.state.competency_extractor = CompetencyExtractor(runner, app.state.rubrics, 120)
    return TestClient(app)


def post(client, **changes):
    payload = {
        "requestId": str(uuid4()),
        "source": "TEXT",
        "docType": "JOB_DESCRIPTION",
        "text": "Java 개발자를 채용합니다.",
    }
    payload.update(changes)
    return client.post("/internal/v1/document-analysis", json=payload, headers={"X-Internal-Token": INTERNAL_TOKEN})


def test_internal_auth_required(client):
    assert client.post("/internal/v1/document-analysis", json={}).status_code == 401


def test_text_jd_competencies_core_values_and_source_evidence(client, llm):
    response = post(client, text="Java 개발자를 채용합니다. 우리는 고객에서 출발합니다.")
    assert response.status_code == 200
    body = response.json()
    # 인용이 본문에 없는 역량만 빠지고 나머지는 남는다.
    assert body["competencies"] == [{"name": "Java", "description": "Java 설명", "evidence": "Java 개발자"}]
    assert body["coreValues"] == [
        {"name": "고객 중심", "description": "고객 중심 설명", "evidence": "고객에서 출발합니다"}
    ]
    assert "<document" in llm.prompts[0][1]


def test_non_jd_text_and_pdf_need_no_llm(client, llm):
    response = post(client, docType="COVER_LETTER")
    assert (response.json()["competencies"], response.json()["coreValues"], llm.calls) == ([], [], 0)
    response = post(client, source="FILE", pdfBase64=base64.b64encode(pdf()).decode(), docType="COVER_LETTER")
    assert response.status_code == 200
    assert response.json()["text"] == "real PDF text"


@pytest.mark.parametrize("text", ["", " " * 4, "x" * 100_001])
def test_input_text_boundaries(client, text):
    assert post(client, text=text).status_code == 400
