"""경험 면접."""

from fastapi import APIRouter, FastAPI, Request

from app.api.deps import Deps
from app.enums import CompanyType
from app.schemas.experience import (
    ExperienceFitRequest,
    ExperienceFitResponse,
    ExperienceThreadRequest,
    QuestionSetRequest,
    QuestionSetResponse,
    TurnCheckResponse,
)
from app.schemas.threads import ThreadEvaluationResponse, TurnCheckRequest
from app.services.experience.document_excerpts import DocumentExcerpter
from app.services.experience.experience_fit import ExperienceFitJudge
from app.services.experience.public import PublicThreadEvaluator, PublicTurnChecker
from app.services.experience.question_generator import QuestionGenerator
from app.services.experience.question_validator import QuestionLimits
from app.services.experience.thread_evaluator import ExperienceThreadEvaluator
from app.services.experience.turn_checker import TurnChecker

router = APIRouter(prefix="/experience")


def install(app: FastAPI, deps: Deps) -> None:
    settings = deps.settings
    limits = QuestionLimits(
        document_max_chars=settings.exp_document_max_chars,
        question_max_chars=settings.exp_question_max_chars,
        quote_min_chars=settings.exp_quote_min_chars,
        duplicate_jaccard=settings.exp_duplicate_jaccard,
        questions_per_experience=settings.exp_questions_per_experience,
        extra_candidates=settings.exp_extra_candidates,
        max_regenerations=settings.exp_max_regenerations,
    )
    app.state.question_generator = QuestionGenerator(
        deps.llm_runner,
        deps.rubrics,
        limits,
        settings.exp_question_set_timeout_s,
        # 발췌는 임베딩 시간 초과 한 번만큼만 기다린다.
        DocumentExcerpter(deps.embedding_client, settings.exp_document_max_chars, settings.embedding_timeout_s),
    )
    app.state.turn_checker = TurnChecker(
        deps.llm_runner, deps.rubrics, settings.max_probes_per_main, settings.max_stt_retries
    )
    app.state.thread_evaluator = ExperienceThreadEvaluator(
        deps.llm_runner, deps.rubrics, settings.thread_evaluation_timeout_s
    )
    app.state.experience_fit_judge = ExperienceFitJudge(
        deps.llm_runner, deps.rubrics, settings.thread_evaluation_timeout_s
    )
    # 공기업은 질문 생성만 사기업 생성기를 같이 쓰고, 답변 점검과 판정은 공기업 프롬프트로 한다.
    app.state.public_turn_checker = PublicTurnChecker(deps.llm_runner, deps.rubrics, settings.max_stt_retries)
    app.state.public_thread_evaluator = PublicThreadEvaluator(
        deps.llm_runner, deps.rubrics, settings.thread_evaluation_timeout_s
    )


@router.post("/question-sets")
async def generate_questions(body: QuestionSetRequest, request: Request) -> QuestionSetResponse:
    service: QuestionGenerator = request.app.state.question_generator
    return await service.generate(body)


@router.post("/turn-checks")
async def check_turn(body: TurnCheckRequest, request: Request) -> TurnCheckResponse:
    if body.company_type is CompanyType.PUBLIC:
        public: PublicTurnChecker = request.app.state.public_turn_checker
        return await public.check(body)
    service: TurnChecker = request.app.state.turn_checker
    return await service.check(body)


@router.post("/thread-evaluations")
async def evaluate_thread(body: ExperienceThreadRequest, request: Request) -> ThreadEvaluationResponse:
    if body.company_type is CompanyType.PUBLIC:
        public: PublicThreadEvaluator = request.app.state.public_thread_evaluator
        return await public.evaluate(body)
    service: ExperienceThreadEvaluator = request.app.state.thread_evaluator
    return await service.evaluate(body)


@router.post("/experience-fits")
async def judge_experience_fit(body: ExperienceFitRequest, request: Request) -> ExperienceFitResponse:
    service: ExperienceFitJudge = request.app.state.experience_fit_judge
    return await service.judge(body)
