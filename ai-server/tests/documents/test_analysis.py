import base64
import io
import json
from types import SimpleNamespace
from uuid import uuid4

import pytest
from fastapi.testclient import TestClient
from pypdf import PdfWriter
from pypdf.generic import DecodedStreamObject, DictionaryObject, NameObject

from app.core.errors import AppError
from app.main import create_app
from app.services import document_sources as sources
from tests.fakes import EMBEDDING, INTERNAL_TOKEN, PROVIDER_MODELS, make_settings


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


@pytest.fixture
def client():
    app = create_app(make_settings(), PROVIDER_MODELS, EMBEDDING)

    class Runner:
        async def run(self, task, prompt, schema, **kwargs):
            assert "document" in json.loads(prompt.user)
            return SimpleNamespace(
                data={"competencies": [{"name": "Java", "description": "Java 개발", "evidence": "Java"}]}
            )

    app.state.llm_runner = Runner()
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


def test_text_jd_competencies_and_source_evidence(client):
    response = post(client)
    assert response.status_code == 200
    assert response.json()["competencies"][0]["evidence"] == "Java"
    assert post(client, text="본문에 없는 근거").status_code == 502


def test_non_jd_text_and_pdf_need_no_llm(client):
    assert post(client, docType="COVER_LETTER").json()["competencies"] == []
    response = post(client, source="FILE", pdfBase64=base64.b64encode(pdf()).decode(), docType="COVER_LETTER")
    assert response.status_code == 200
    assert response.json()["text"] == "real PDF text"


@pytest.mark.parametrize("text", ["", " " * 4, "x" * 100_001])
def test_input_text_boundaries(client, text):
    assert post(client, text=text).status_code == 400
