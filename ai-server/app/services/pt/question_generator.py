"""PT 발표가 끝난 뒤 질의응답 질문을 만든다."""

from app.core.errors import AppError, ErrorCode
from app.core.providers import LLMTask
from app.domain.text import unescape_data
from app.enums import CompanyType, InterviewType
from app.prompts.pt import question_prompt, question_schema
from app.rubrics.registry import RubricRegistry
from app.schemas.pt import PtQuestion, PtQuestionSetRequest, PtQuestionSetResponse
from app.schemas.threads import RubricMeta
from app.services.llm_runner import LLMRunner

MAX_QUESTION_CHARS = 500


class PtQuestionGenerator:
    def __init__(self, runner: LLMRunner, rubrics: RubricRegistry) -> None:
        self._runner = runner
        self._rubrics = rubrics

    async def generate(self, request: PtQuestionSetRequest) -> PtQuestionSetResponse:
        # PT는 사기업만 있다 (40_pt).
        bundle = self._rubrics.get(InterviewType.PT, CompanyType.PRIVATE)
        units = bundle.task.job_competencies
        prompt = question_prompt(bundle, request.article, request.presentation, request.memo, request.question_count)
        run = await self._runner.run(
            LLMTask.PT_QUESTION_GENERATION, prompt, question_schema(units), request_id=str(request.request_id)
        )
        questions: list[PtQuestion] = []
        for item in run.data["questions"]:
            text = unescape_data(item["text"]).strip()
            if text and len(text) <= MAX_QUESTION_CHARS and text not in {q.text for q in questions}:
                intent = unescape_data(item["intent"]).strip()
                questions.append(PtQuestion(text=text, target_unit_id=item["target_unit_id"], intent=intent))
        if not questions:
            raise AppError(ErrorCode.QUESTION_GENERATION_FAILED, "PT 질문을 만들지 못했다", retryable=True)
        # 발표와 질의응답을 한 스레드로 판정하므로 모든 능력단위가 목표다.
        meta = RubricMeta(
            target_unit_ids=[unit.unit_id for unit in units],
            target_criteria_ids=[criterion for unit in units for criterion in unit.criterion_ids],
        )
        return PtQuestionSetResponse(
            request_id=request.request_id,
            questions=questions[: request.question_count],
            presentation_meta=meta,
            llm=run.meta,
        )
