"""CS 면접."""

from fastapi import APIRouter, Request

from app.schemas.cs import (
    CsThreadFeedbackRequest,
    CsThreadFeedbackResponse,
    CsTurnEvaluationRequest,
    CsTurnEvaluationResponse,
)
from app.services.cs.thread_feedback import CsThreadFeedback
from app.services.cs.turn_evaluator import CsTurnEvaluator

router = APIRouter(prefix="/cs")


@router.post("/turn-evaluations")
async def evaluate_turn(body: CsTurnEvaluationRequest, request: Request) -> CsTurnEvaluationResponse:
    service: CsTurnEvaluator = request.app.state.cs_turn_evaluator
    return await service.evaluate(body)


@router.post("/thread-feedbacks")
async def create_feedback(body: CsThreadFeedbackRequest, request: Request) -> CsThreadFeedbackResponse:
    service: CsThreadFeedback = request.app.state.cs_thread_feedback
    return await service.create(body)
