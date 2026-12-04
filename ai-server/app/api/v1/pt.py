"""PT 면접."""

from fastapi import APIRouter, FastAPI, Request

from app.api.deps import Deps
from app.schemas.pt import PtQuestionSetRequest, PtQuestionSetResponse, PtThreadRequest
from app.schemas.threads import ThreadEvaluationResponse
from app.services.pt.question_generator import PtQuestionGenerator
from app.services.pt.thread_evaluator import PtThreadEvaluator

router = APIRouter(prefix="/pt")


def install(app: FastAPI, deps: Deps) -> None:
    app.state.pt_question_generator = PtQuestionGenerator(deps.llm_runner, deps.rubrics)
    app.state.pt_thread_evaluator = PtThreadEvaluator(
        deps.llm_runner, deps.rubrics, deps.settings.thread_evaluation_timeout_s
    )


@router.post("/question-sets")
async def generate_questions(body: PtQuestionSetRequest, request: Request) -> PtQuestionSetResponse:
    service: PtQuestionGenerator = request.app.state.pt_question_generator
    return await service.generate(body)


@router.post("/thread-evaluations")
async def evaluate_thread(body: PtThreadRequest, request: Request) -> ThreadEvaluationResponse:
    service: PtThreadEvaluator = request.app.state.pt_thread_evaluator
    return await service.evaluate(body)
