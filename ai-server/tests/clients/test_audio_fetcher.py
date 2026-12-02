import asyncio
from collections.abc import AsyncIterator, Callable
from typing import Any

import httpx2
import pytest

from app.clients.audio_fetcher import AudioFetcher
from app.core.errors import AppError, ErrorCode

URL = "https://bucket.s3.ap-northeast-2.amazonaws.com/a.webm?X-Amz-Signature=secret"


async def fetch(handler: Callable[[httpx2.Request], Any], url: str = URL, max_bytes: int = 10, timeout_s: float = 1):
    async with httpx2.AsyncClient(transport=httpx2.MockTransport(handler)) as http_client:
        return await AudioFetcher(http_client, max_bytes, timeout_s).fetch(url)


async def fetch_error(handler: Callable[[httpx2.Request], Any], url: str = URL, timeout_s: float = 1) -> AppError:
    with pytest.raises(AppError) as caught:
        await fetch(handler, url, timeout_s=timeout_s)
    assert "secret" not in str(caught.value)
    return caught.value


def ok(_: httpx2.Request) -> httpx2.Response:
    return httpx2.Response(200, content=b"0123456789")


@pytest.mark.parametrize(
    "host",
    [
        "bucket.s3.ap-northeast-2.amazonaws.com",
        "my.bucket.s3.amazonaws.com",
        "s3.ap-northeast-2.amazonaws.com",
        "bucket.s3-ap-northeast-2.amazonaws.com",
        "bucket.s3.dualstack.ap-northeast-2.amazonaws.com",
    ],
)
async def test_downloads_up_to_the_limit(host: str) -> None:
    assert await fetch(ok, f"https://{host}/a.webm?X-Amz-Signature=s") == b"0123456789"


@pytest.mark.parametrize(
    "url",
    [
        "http://bucket.s3.amazonaws.com/a?X-Amz-Signature=secret",
        "https://bucket.s3.amazonaws.com/a",
        "https://bucket.s3.amazonaws.com:8443/a?X-Amz-Signature=secret",
        "https://169.254.169.254/latest/meta-data?X-Amz-Signature=secret",
        "https://localhost/a?X-Amz-Signature=secret",
        "https://s3.amazonaws.com.evil.com/a?X-Amz-Signature=secret",
        "https://evil.com/s3.amazonaws.com?X-Amz-Signature=secret",
        "https://s3.amazonaws.com@evil.com/a?X-Amz-Signature=secret",
        "https://ec2-1-2-3-4.compute.amazonaws.com/a?X-Amz-Signature=secret",
        "https://bucket.s3.amazonaws.com:port/a?X-Amz-Signature=secret",
        "https://[broken/a?X-Amz-Signature=secret",
        "file:///etc/passwd",
        "not a url",
    ],
)
async def test_rejects_other_urls_without_requesting(url: str) -> None:
    def fail(_: httpx2.Request) -> httpx2.Response:
        raise AssertionError("요청하면 안 된다")

    assert (await fetch_error(fail, url)).code is ErrorCode.INVALID_INPUT


async def test_rejects_oversized_stream_without_content_length() -> None:
    sent = 0

    async def chunks() -> AsyncIterator[bytes]:
        nonlocal sent
        for _ in range(100):
            sent += 1
            yield b"0123456"

    error = await fetch_error(lambda _: httpx2.Response(200, content=chunks()))
    assert error.code is ErrorCode.INVALID_INPUT
    assert sent < 100


@pytest.mark.parametrize("status", [302, 403, 404, 500])
async def test_non_200_is_fetch_failure(status: int) -> None:
    headers = {"location": "https://bucket.s3.amazonaws.com/b?X-Amz-Signature=x"}
    error = await fetch_error(lambda _: httpx2.Response(status, headers=headers))
    assert error.code is ErrorCode.AUDIO_FETCH_FAILED


async def test_connection_error_and_timeout() -> None:
    def refuse(_: httpx2.Request) -> httpx2.Response:
        raise httpx2.ConnectError("refused")

    async def slow(_: httpx2.Request) -> httpx2.Response:
        await asyncio.sleep(5)
        return ok(_)

    assert (await fetch_error(refuse)).code is ErrorCode.AUDIO_FETCH_FAILED
    assert (await fetch_error(slow, timeout_s=0.05)).code is ErrorCode.AUDIO_FETCH_FAILED
