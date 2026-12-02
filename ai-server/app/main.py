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
from app.services.cs.similarity import SimilarityService
from app.services.cs.thread_feedback import CsThreadFeedback
from app.services.cs.turn_evaluator import CsTurnEvaluator
from app.services.documents.competency_extractor import CompetencyExtractor
from app.services.embedding_service import EmbeddingService
from app.services.experience.question_generator import QuestionGenerator
from app.services.experience.question_validator import QuestionLimits
from app.services.experience.thread_evaluator import ExperienceThreadEvaluator
from app.services.experience.turn_checker import TurnChecker
from app.services.llm_runner import LLMRunner
from app.services.personality.question_planner import QuestionPlanner
from app.services.personality.thread_evaluator import PersonalityThreadEvaluator
from app.services.personality.turn_checker import PersonalityTurnChecker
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
    llm_runner = LLMRunner(clients, task_models, settings.llm_max_concurrency)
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
    # 라우터가 직접 쓰는 곳(#107 서류 분석)이 있어 앱 상태에도 둔다.
    app.state.llm_runner = llm_runner
    app.state.rubrics = rubrics
    app.state.competency_extractor = CompetencyExtractor(llm_runner, rubrics, settings.competency_timeout_s)
    question_limits = QuestionLimits(
        document_max_chars=settings.exp_document_max_chars,
        question_max_chars=settings.exp_question_max_chars,
        quote_min_chars=settings.exp_quote_min_chars,
        duplicate_jaccard=settings.exp_duplicate_jaccard,
        questions_per_experience=settings.exp_questions_per_experience,
        extra_candidates=settings.exp_extra_candidates,
        max_regenerations=settings.exp_max_regenerations,
    )
    app.state.question_generator = QuestionGenerator(
        llm_runner, rubrics, question_limits, settings.exp_question_set_timeout_s
    )
    app.state.turn_checker = TurnChecker(llm_runner, rubrics, settings.max_probes_per_main, settings.max_stt_retries)
    app.state.thread_evaluator = ExperienceThreadEvaluator(llm_runner, rubrics, settings.thread_evaluation_timeout_s)
    app.state.cs_turn_evaluator = CsTurnEvaluator(
        llm_runner,
        rubrics,
        SimilarityService(embedding_client, embedding.model, settings.cs_similarity_timeout_s),
        settings.max_stt_retries,
        settings.cs_draft_max_chars,
    )
    app.state.cs_thread_feedback = CsThreadFeedback(llm_runner, rubrics, settings.thread_evaluation_timeout_s)
    app.state.personality_question_planner = QuestionPlanner(rubrics)
    app.state.personality_turn_checker = PersonalityTurnChecker(
        llm_runner, rubrics, settings.max_probes_per_main, settings.max_stt_retries
    )
    app.state.personality_thread_evaluator = PersonalityThreadEvaluator(
        llm_runner, rubrics, settings.thread_evaluation_timeout_s
    )
    app.state.question_answer_generator = QuestionAnswerGenerator(llm_runner, settings.question_answer_timeout_s)
    app.state.scoring_service = ScoringService(rubrics)
    app.state.stt_service = SttService(fetcher, azure, settings.stt_content_type_names, settings.stt_timeout_s)
    app.state.tts_service = TtsService(azure, settings.tts_voice_names, settings.tts_timeout_s)
    app.state.embedding_service = EmbeddingService(embedding_client)
    register_error_handlers(app)
    app.include_router(health.router)
    app.include_router(v1.router)
    return app
