"""API 모듈이 서비스를 만들 때 함께 쓰는 의존성. create_app이 한 번 만들어 각 모듈의 install에 넘긴다."""

from dataclasses import dataclass

import httpx2

from app.clients.embedding_client import EmbeddingClient
from app.core.providers import EmbeddingSpec
from app.core.settings import Settings
from app.rubrics.registry import RubricRegistry
from app.services.llm_runner import LLMRunner


@dataclass(frozen=True)
class Deps:
    settings: Settings
    llm_runner: LLMRunner
    rubrics: RubricRegistry
    # 외부 HTTP 호출을 함께 쓰는 클라이언트. 시간 제한은 호출마다 asyncio.timeout으로 건다.
    http_client: httpx2.AsyncClient
    embedding: EmbeddingSpec
    embedding_client: EmbeddingClient
