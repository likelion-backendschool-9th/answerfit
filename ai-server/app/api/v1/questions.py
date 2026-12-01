"""문제은행."""

from fastapi import APIRouter, Request

from app.schemas.questions import QuestionAnswerRequest, QuestionAnswerResponse
from app.services.questions.answer_generator import QuestionAnswerGenerator

router = APIRouter()


@router.post("/question-answers")
async def generate_answer(body: QuestionAnswerRequest, request: Request) -> QuestionAnswerResponse:
    service: QuestionAnswerGenerator = request.app.state.question_answer_generator
    return await service.generate(body)
