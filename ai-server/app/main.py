"""FastAPI 앱 생성. 실행은 `uvicorn --factory app.main:create_app`으로 한다.

공용 의존성만 여기서 만든다. 기능별 서비스는 각 API 모듈의 install이 만든다(app/api/v1/router.py).
"""

import asyncio
from collections.abc import AsyncIterator, Mapping
from contextlib import asynccontextmanager
from pathlib import Path

import httpx2
from fastapi import FastAPI

from app.api import health
from app.api.deps import Deps
from app.api.v1 import router as v1
from app.clients.embedding_client import EmbeddingClient
from app.clients.llm.factory import build_clients
from app.core.errors import register_error_handlers
from app.core.logging import configure_logging
from app.core.providers import (
    EMBEDDING,
    PROVIDER_MODELS,
    EmbeddingSpec,
    LLMProvider,
    LLMTask,
    ModelSpec,
    api_key,
    start_provider,
    validate_providers,
)
from app.core.settings import Settings, load_settings
from app.rubrics.loader import DATA_DIR, load_bundles
from app.rubrics.registry import RubricRegistry
from app.services.llm_runner import LLMRunner


def create_app(
    settings: Settings | None = None,
    provider_models: Mapping[LLMProvider, Mapping[LLMTask, ModelSpec]] = PROVIDER_MODELS,
    embedding: EmbeddingSpec = EMBEDDING,
    rubric_dir: Path = DATA_DIR,
) -> FastAPI:
    configure_logging()
    settings = settings or load_settings()
    validate_providers(settings, provider_models, embedding)
    provider = start_provider(settings, provider_models)
    rubrics = RubricRegistry(load_bundles(rubric_dir))
    clients = build_clients(settings, provider_models)
    http_client = httpx2.AsyncClient(timeout=None)
    embedding_key = api_key(settings, embedding.provider).get_secret_value()
    embedding_client = EmbeddingClient(embedding_key, embedding.model, settings.embedding_timeout_s)
    deps = Deps(
        settings=settings,
        llm_runner=LLMRunner(clients, provider_models[provider], settings.llm_max_concurrency),
        rubrics=rubrics,
        http_client=http_client,
        embedding=embedding,
        embedding_client=embedding_client,
    )

    @asynccontextmanager
    async def lifespan(_: FastAPI) -> AsyncIterator[None]:
        yield
        for client in (*clients.values(), embedding_client, http_client):
            await client.aclose()

    # 외부에 열지 않는 서버라 OpenAPI 문서 경로도 닫는다.
    app = FastAPI(title="AnswerFit AI Server", lifespan=lifespan, openapi_url=None)
    app.state.document_slots = asyncio.Semaphore(2)
    app.state.settings = settings
    app.state.rubrics = rubrics
    # 라우터가 직접 쓰는 곳(#107 서류 분석)이 있어 앱 상태에도 둔다.
    app.state.llm_runner = deps.llm_runner
    # 관리자가 고른 제공자로 바꿀 때 쓴다(llm_status.py).
    app.state.provider_models = provider_models
    app.state.llm_provider = provider
    for module in v1.api_modules():
        module.install(app, deps)
    register_error_handlers(app)
    app.include_router(health.router)
    app.include_router(v1.router)
    return app
