"""FastAPI 앱 생성. 실행은 `uvicorn --factory app.main:create_app`으로 한다."""

from collections.abc import AsyncIterator, Mapping
from contextlib import asynccontextmanager
from pathlib import Path

import httpx2
from fastapi import FastAPI

from app.api import health
from app.api.v1 import router as v1
from app.clients.audio_fetcher import AudioFetcher
from app.clients.azure_speech import AzureSpeechClient
from app.clients.embedding_client import EmbeddingClient
from app.clients.llm.factory import build_clients
from app.core.errors import register_error_handlers
from app.core.logging import configure_logging
from app.core.providers import EMBEDDING, TASK_MODELS, EmbeddingSpec, LLMTask, ModelSpec, api_key, validate_providers
from app.core.settings import Settings, load_settings
from app.rubrics.loader import DATA_DIR, load_bundles
from app.rubrics.registry import RubricRegistry
from app.services.embedding_service import EmbeddingService
from app.services.llm_runner import LLMRunner
from app.services.questions.answer_generator import QuestionAnswerGenerator
from app.services.scoring_service import ScoringService
from app.services.speech.stt_service import SttService
from app.services.speech.tts_service import TtsService


def create_app(
    settings: Settings | None = None,
    task_models: Mapping[LLMTask, ModelSpec] = TASK_MODELS,
    embedding: EmbeddingSpec = EMBEDDING,
    rubric_dir: Path = DATA_DIR,
) -> FastAPI:
    configure_logging()
    settings = settings or load_settings()
    validate_providers(settings, task_models, embedding)
    rubrics = RubricRegistry(load_bundles(rubric_dir))
    clients = build_clients(settings, task_models)
    # 시간 제한은 호출마다 asyncio.timeout으로 건다.
    http_client = httpx2.AsyncClient(timeout=None)
    azure = AzureSpeechClient(http_client, settings.azure_speech_key.get_secret_value(), settings.azure_speech_region)
    fetcher = AudioFetcher(http_client, settings.audio_max_bytes, settings.audio_fetch_timeout_s)
    embedding_key = api_key(settings, embedding.provider).get_secret_value()
    embedding_client = EmbeddingClient(embedding_key, embedding.model, settings.embedding_timeout_s)

    @asynccontextmanager
    async def lifespan(_: FastAPI) -> AsyncIterator[None]:
        yield
        for client in (*clients.values(), embedding_client, http_client):
            await client.aclose()

    # 외부에 열지 않는 서버라 OpenAPI 문서 경로도 닫는다.
    app = FastAPI(title="AnswerFit AI Server", lifespan=lifespan, openapi_url=None)
    app.state.settings = settings
    app.state.rubrics = rubrics
    llm_runner = LLMRunner(clients, task_models, settings.llm_max_concurrency)
    # 라우터가 직접 쓰는 곳(#107 서류 분석)이 있어 앱 상태에도 둔다.
    app.state.llm_runner = llm_runner
    app.state.question_answer_generator = QuestionAnswerGenerator(llm_runner, settings.question_answer_timeout_s)
    app.state.stt_service = SttService(fetcher, azure, settings.stt_content_type_names, settings.stt_timeout_s)
    app.state.tts_service = TtsService(azure, settings.tts_voice_names, settings.tts_timeout_s)
    app.state.embedding_service = EmbeddingService(embedding_client)
    app.state.scoring_service = ScoringService(rubrics)
    register_error_handlers(app)
    app.include_router(health.router)
    app.include_router(v1.router)
    return app
