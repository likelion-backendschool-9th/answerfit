"""PT 면접. 사기업은 기사로, 공기업은 NCS 발표과제로 진행한다."""

from fastapi import APIRouter, FastAPI, Request

from app.api.deps import Deps
from app.enums import CompanyType
from app.schemas.pt import PtQuestionSetRequest, PtQuestionSetResponse, PtTaskList, PtTaskListRequest, PtThreadRequest
from app.schemas.threads import ThreadEvaluationResponse
from app.services.pt.public import PublicPtQuestionGenerator, PublicPtThreadEvaluator, offered_tasks
from app.services.pt.question_generator import PtQuestionGenerator
from app.services.pt.thread_evaluator import PtThreadEvaluator

router = APIRouter(prefix="/pt")


def install(app: FastAPI, deps: Deps) -> None:
    timeout_s = deps.settings.thread_evaluation_timeout_s
    app.state.pt_question_generator = PtQuestionGenerator(deps.llm_runner, deps.rubrics)
    app.state.pt_thread_evaluator = PtThreadEvaluator(deps.llm_runner, deps.rubrics, timeout_s)
    app.state.public_pt_question_generator = PublicPtQuestionGenerator(deps.llm_runner, deps.rubrics)
    app.state.public_pt_thread_evaluator = PublicPtThreadEvaluator(
        deps.llm_runner, deps.rubrics, deps.settings.public_pt_thread_evaluation_timeout_s
    )


@router.post("/tasks")
async def list_tasks(body: PtTaskListRequest) -> PtTaskList:
    """공기업 PT 과제 후보. 사기업은 Spring이 뉴스에서 기사를 고른다."""
    return offered_tasks(body)


@router.post("/question-sets")
async def generate_questions(body: PtQuestionSetRequest, request: Request) -> PtQuestionSetResponse:
    if body.company_type is CompanyType.PUBLIC:
        public: PublicPtQuestionGenerator = request.app.state.public_pt_question_generator
        return await public.generate(body)
    service: PtQuestionGenerator = request.app.state.pt_question_generator
    return await service.generate(body)


@router.post("/thread-evaluations")
async def evaluate_thread(body: PtThreadRequest, request: Request) -> ThreadEvaluationResponse:
    if body.company_type is CompanyType.PUBLIC:
        public: PublicPtThreadEvaluator = request.app.state.public_pt_thread_evaluator
        return await public.evaluate(body)
    service: PtThreadEvaluator = request.app.state.pt_thread_evaluator
    return await service.evaluate(body)
