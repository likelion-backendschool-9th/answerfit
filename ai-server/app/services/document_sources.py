"""문서 원본 읽기. URL은 허용 출처·공인 IP에 TLS로 직접 연결하며 리다이렉트하지 않는다."""

import base64
import binascii
import http.client
import ipaddress
import json
import socket
import ssl
import subprocess
import sys
import time
from html.parser import HTMLParser
from urllib.parse import urlsplit

from app.core.errors import AppError, ErrorCode

MAX_TEXT = 100_000


def unavailable(message: str) -> AppError:
    return AppError(ErrorCode.DOCUMENT_TEXT_UNAVAILABLE, message)


def pdf_text(encoded: str) -> str:
    try:
        data = base64.b64decode(encoded, validate=True)
        if not data.startswith(b"%PDF-") or len(data) > 5 * 1024 * 1024:
            raise ValueError()
        result = subprocess.run(
            [sys.executable, "-m", "app.services.pdf_text"],
            input=data,
            stdout=subprocess.PIPE,
            stderr=subprocess.DEVNULL,
            timeout=15,
            check=True,
        )
        text = json.loads(result.stdout)
        if not isinstance(text, str) or not text.strip() or len(text) > MAX_TEXT:
            raise ValueError()
        return text
    except (ValueError, binascii.Error, subprocess.SubprocessError) as exc:
        raise unavailable("PDF를 읽지 못했어요. 암호·스캔 문서는 텍스트를 붙여 넣어 주세요.") from exc


class _Text(HTMLParser):
    def __init__(self) -> None:
        super().__init__()
        self.hidden = 0
        self.chunks: list[str] = []

    def handle_starttag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        if tag in {"script", "style", "noscript"}:
            self.hidden += 1

    def handle_endtag(self, tag: str) -> None:
        if tag in {"script", "style", "noscript"}:
            self.hidden = max(0, self.hidden - 1)

    def handle_data(self, data: str) -> None:
        if not self.hidden:
            self.chunks.append(data)


def public_addresses(host: str) -> list[str]:
    addresses = sorted({str(row[4][0]) for row in socket.getaddrinfo(host, 443, type=socket.SOCK_STREAM)})
    if not addresses or any(not ipaddress.ip_address(address).is_global for address in addresses):
        raise unavailable("내부 주소는 읽을 수 없어요.")
    return addresses


class _PinnedHTTPS(http.client.HTTPSConnection):
    def __init__(self, host: str, address: str):
        self.context = ssl.create_default_context()
        super().__init__(host, 443, timeout=3, context=self.context)
        self.address = address

    def connect(self) -> None:
        # 검사한 IP로 접속하고 원래 호스트로 인증서를 검증한다. DNS를 다시 조회하지 않는다.
        raw = socket.create_connection((self.address, 443), timeout=3)
        try:
            self.sock = self.context.wrap_socket(raw, server_hostname=self.host)
        except Exception:
            raw.close()
            raise


def url_text(url: str, allowed_hosts: str) -> str:
    try:
        parsed = urlsplit(url)
        host = (parsed.hostname or "").lower()
        allowed = {entry.strip().lower() for entry in allowed_hosts.split(",") if entry.strip()}
        if (
            parsed.scheme != "https"
            or parsed.port not in {None, 443}
            or parsed.username
            or parsed.password
            or host not in allowed
        ):
            raise unavailable("허용한 HTTPS 출처만 분석해요. 본문을 텍스트로 붙여 넣어 주세요.")
        address = public_addresses(host)[0]
        connection = _PinnedHTTPS(host, address)
        try:
            deadline = time.monotonic() + 10
            connection.request(
                "GET",
                (parsed.path or "/") + ("?" + parsed.query if parsed.query else ""),
                headers={"Accept": "text/html,text/plain", "Accept-Encoding": "identity"},
            )
            response = connection.getresponse()
            media = response.headers.get_content_type()
            if (
                response.status != 200
                or media not in {"text/html", "text/plain"}
                or response.getheader("Content-Encoding", "identity") != "identity"
            ):
                raise unavailable("링크 본문을 읽지 못했어요. 이동 링크·로그인 페이지는 텍스트를 붙여 넣어 주세요.")
            data = bytearray()
            while True:
                if time.monotonic() > deadline:
                    raise TimeoutError()
                chunk = response.read1(65536)
                if not chunk:
                    break
                data.extend(chunk)
                if len(data) > 2 * 1024 * 1024:
                    raise ValueError()
            text = data.decode(response.headers.get_content_charset() or "utf-8", errors="strict")
        finally:
            connection.close()
        if media == "text/html":
            parser = _Text()
            parser.feed(text)
            text = "\n".join(chunk.strip() for chunk in parser.chunks if chunk.strip())
        if not text.strip() or len(text) > MAX_TEXT:
            raise ValueError()
        return text.strip()
    except AppError:
        raise
    except (OSError, ValueError, http.client.HTTPException, UnicodeError, LookupError) as exc:
        raise unavailable("링크 본문을 읽지 못했어요. 텍스트로 붙여 넣어 주세요.") from exc
