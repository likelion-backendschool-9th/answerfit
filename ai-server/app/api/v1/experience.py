"""경험 면접."""

from fastapi import APIRouter, Request

from app.schemas.experience import (
    ExperienceThreadRequest,
    QuestionSetRequest,
    QuestionSetResponse,
    TurnCheckResponse,
)
from app.schemas.threads import ThreadEvaluationResponse, TurnCheckRequest
from app.services.experience.question_generator import QuestionGenerator
from app.services.experience.thread_evaluator import ExperienceThreadEvaluator
from app.services.experience.turn_checker import TurnChecker

router = APIRouter(prefix="/experience")


@router.post("/question-sets")
async def generate_questions(body: QuestionSetRequest, request: Request) -> QuestionSetResponse:
    service: QuestionGenerator = request.app.state.question_generator
    return await service.generate(body)


@router.post("/turn-checks")
async def check_turn(body: TurnCheckRequest, request: Request) -> TurnCheckResponse:
    service: TurnChecker = request.app.state.turn_checker
    return await service.check(body)


@router.post("/thread-evaluations")
async def evaluate_thread(body: ExperienceThreadRequest, request: Request) -> ThreadEvaluationResponse:
    service: ExperienceThreadEvaluator = request.app.state.thread_evaluator
    return await service.evaluate(body)
