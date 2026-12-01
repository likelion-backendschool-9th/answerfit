"""인성 면접."""

from fastapi import APIRouter, Request

from app.schemas.personality import (
    PersonalityQuestionSetRequest,
    PersonalityQuestionSetResponse,
    PersonalityThreadRequest,
    PersonalityTurnCheckRequest,
    PersonalityTurnCheckResponse,
)
from app.schemas.threads import ThreadEvaluationResponse
from app.services.personality.question_planner import QuestionPlanner
from app.services.personality.thread_evaluator import PersonalityThreadEvaluator
from app.services.personality.turn_checker import PersonalityTurnChecker

router = APIRouter(prefix="/personality")


@router.post("/question-sets")
async def plan_questions(body: PersonalityQuestionSetRequest, request: Request) -> PersonalityQuestionSetResponse:
    service: QuestionPlanner = request.app.state.personality_question_planner
    return await service.plan(body)


@router.post("/turn-checks")
async def check_turn(body: PersonalityTurnCheckRequest, request: Request) -> PersonalityTurnCheckResponse:
    service: PersonalityTurnChecker = request.app.state.personality_turn_checker
    return await service.check(body)


@router.post("/thread-evaluations")
async def evaluate_thread(body: PersonalityThreadRequest, request: Request) -> ThreadEvaluationResponse:
    service: PersonalityThreadEvaluator = request.app.state.personality_thread_evaluator
    return await service.evaluate(body)
