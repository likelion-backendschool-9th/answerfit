"""CS 면접."""

from fastapi import APIRouter, FastAPI, Request

from app.api.deps import Deps
from app.schemas.cs import (
    CsThreadFeedbackRequest,
    CsThreadFeedbackResponse,
    CsTurnEvaluationRequest,
    CsTurnEvaluationResponse,
)
from app.services.cs.similarity import SimilarityService
from app.services.cs.thread_feedback import CsThreadFeedback
from app.services.cs.turn_evaluator import CsTurnEvaluator

router = APIRouter(prefix="/cs")


def install(app: FastAPI, deps: Deps) -> None:
    settings = deps.settings
    similarity = SimilarityService(deps.embedding_client, deps.embedding.model, settings.cs_similarity_timeout_s)
    app.state.cs_turn_evaluator = CsTurnEvaluator(
        deps.llm_runner, deps.rubrics, similarity, settings.max_stt_retries, settings.cs_draft_max_chars
    )
    app.state.cs_thread_feedback = CsThreadFeedback(deps.llm_runner, deps.rubrics, settings.thread_evaluation_timeout_s)


@router.post("/turn-evaluations")
async def evaluate_turn(body: CsTurnEvaluationRequest, request: Request) -> CsTurnEvaluationResponse:
    service: CsTurnEvaluator = request.app.state.cs_turn_evaluator
    return await service.evaluate(body)


@router.post("/thread-feedbacks")
async def create_feedback(body: CsThreadFeedbackRequest, request: Request) -> CsThreadFeedbackResponse:
    service: CsThreadFeedback = request.app.state.cs_thread_feedback
    return await service.create(body)
