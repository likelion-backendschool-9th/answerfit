"""문제은행."""

from fastapi import APIRouter, FastAPI, Request

from app.api.deps import Deps
from app.schemas.questions import QuestionAnswerRequest, QuestionAnswerResponse
from app.services.questions.answer_generator import QuestionAnswerGenerator

router = APIRouter()


def install(app: FastAPI, deps: Deps) -> None:
    app.state.question_answer_generator = QuestionAnswerGenerator(
        deps.llm_runner, deps.settings.question_answer_timeout_s
    )


@router.post("/question-answers")
async def generate_answer(body: QuestionAnswerRequest, request: Request) -> QuestionAnswerResponse:
    service: QuestionAnswerGenerator = request.app.state.question_answer_generator
    return await service.generate(body)
