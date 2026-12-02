"""FastAPI 앱 생성. 실행은 `uvicorn --factory app.main:create_app`으로 한다."""

from collections.abc import AsyncIterator, Mapping
from contextlib import asynccontextmanager

from fastapi import FastAPI

from app.api import health
from app.api.v1 import router as v1
from app.clients.llm.factory import build_clients
from app.core.errors import register_error_handlers
from app.core.logging import configure_logging
from app.core.providers import EMBEDDING, TASK_MODELS, EmbeddingSpec, LLMTask, ModelSpec, validate_providers
from app.core.settings import Settings, load_settings
from app.services.llm_runner import LLMRunner
from app.services.questions.answer_generator import QuestionAnswerGenerator


def create_app(
    settings: Settings | None = None,
    task_models: Mapping[LLMTask, ModelSpec] = TASK_MODELS,
    embedding: EmbeddingSpec = EMBEDDING,
) -> FastAPI:
    configure_logging()
    settings = settings or load_settings()
    validate_providers(settings, task_models, embedding)
    clients = build_clients(settings, task_models)

    @asynccontextmanager
    async def lifespan(_: FastAPI) -> AsyncIterator[None]:
        yield
        for client in clients.values():
            await client.aclose()

    # 외부에 열지 않는 서버라 OpenAPI 문서 경로도 닫는다.
    app = FastAPI(title="AnswerFit AI Server", lifespan=lifespan, openapi_url=None)
    app.state.settings = settings
    llm_runner = LLMRunner(clients, task_models, settings.llm_max_concurrency)
    # 라우터가 직접 쓰는 곳(#107 서류 분석)이 있어 앱 상태에도 둔다.
    app.state.llm_runner = llm_runner
    app.state.question_answer_generator = QuestionAnswerGenerator(llm_runner, settings.question_answer_timeout_s)
    register_error_handlers(app)
    app.include_router(health.router)
    app.include_router(v1.router)
    return app
