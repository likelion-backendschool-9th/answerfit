"""S3 presigned URL에서 녹음 파일을 내려받는다."""

import asyncio
import re
from urllib.parse import parse_qs, urlsplit

import httpx2

from app.core.errors import AppError, ErrorCode

# 다른 내부 주소를 대신 호출하는 통로가 되지 않도록 S3 호스트만 허용한다.
_S3_HOST = re.compile(r"([a-z0-9.-]+\.)?s3([.-](dualstack\.)?[a-z0-9-]+)?\.amazonaws\.com")


class AudioFetcher:
    def __init__(self, http_client: httpx2.AsyncClient, max_bytes: int, timeout_s: float) -> None:
        self._http = http_client
        self._max_bytes = max_bytes
        self._timeout_s = timeout_s

    async def fetch(self, url: str) -> bytes:
        _require_presigned_s3_url(url)
        try:
            async with asyncio.timeout(self._timeout_s):
                return await self._download(url)
        except (TimeoutError, httpx2.HTTPError, httpx2.InvalidURL) as exc:
            raise AppError(ErrorCode.AUDIO_FETCH_FAILED, "녹음 파일을 내려받지 못했다") from exc

    async def _download(self, url: str) -> bytes:
        async with self._http.stream("GET", url, follow_redirects=False) as response:
            if response.status_code != 200:
                raise AppError(
                    ErrorCode.AUDIO_FETCH_FAILED, f"녹음 파일을 내려받지 못했다(HTTP {response.status_code})"
                )
            audio = bytearray()
            # Content-Length는 없거나 틀릴 수 있어 실제 받은 크기로 막는다.
            async for chunk in response.aiter_bytes():
                audio += chunk
                if len(audio) > self._max_bytes:
                    raise AppError(ErrorCode.INVALID_INPUT, f"녹음 파일이 {self._max_bytes}바이트를 넘는다")
            return bytes(audio)


def _require_presigned_s3_url(url: str) -> None:
    try:
        parts = urlsplit(url)
        is_https = parts.scheme == "https" and parts.port in (None, 443)
    except ValueError as exc:
        raise AppError(ErrorCode.INVALID_INPUT, "audioUrl 형식이 올바르지 않다") from exc
    is_s3 = _S3_HOST.fullmatch(parts.hostname or "") is not None
    if not (is_https and is_s3 and "X-Amz-Signature" in parse_qs(parts.query)):
        raise AppError(ErrorCode.INVALID_INPUT, "audioUrl은 S3 presigned URL이어야 한다")
