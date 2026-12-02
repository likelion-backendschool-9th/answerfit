"""문제은행 질문의 모범답안과 키워드를 만든다. Spring이 거절할 결과는 돌려주지 않는다."""

import asyncio
import logging
from collections.abc import Sequence

from app.core.errors import AppError, ErrorCode
from app.core.providers import LLMTask
from app.domain.text import norm_for_match, unescape_data
from app.prompts.questions import question_answer_prompt, question_answer_schema
from app.schemas.questions import QuestionAnswerRequest, QuestionAnswerResponse
from app.services.llm_runner import LLMRunner

logger = logging.getLogger(__name__)

# Spring AdminQuestionRules의 입력 상한. 넘으면 Spring이 재시도 없이 실패로 끝낸다.
_MAX_ANSWER_CHARS = 2000
_MAX_KEYWORD_CHARS = 20
_MAX_KEYWORDS = 10
_MAX_ATTEMPTS = 2


class QuestionAnswerGenerator:
    def __init__(self, runner: LLMRunner, timeout_s: float) -> None:
        self._runner = runner
        self._timeout_s = timeout_s

    async def generate(self, request: QuestionAnswerRequest) -> QuestionAnswerResponse:
        try:
            async with asyncio.timeout(self._timeout_s):
                return await self._generate(request)
        except TimeoutError as exc:
            logger.warning("question_answer_timeout generationId=%s", request.generation_id)
            raise AppError(ErrorCode.LLM_TIMEOUT, "답안 생성 시간이 초과되었다") from exc

    async def _generate(self, request: QuestionAnswerRequest) -> QuestionAnswerResponse:
        problem: str | None = None
        for attempt in range(1, _MAX_ATTEMPTS + 1):
            prompt = question_answer_prompt(
                request.major,
                request.content,
                request.hint,
                max_answer_chars=_MAX_ANSWER_CHARS,
                max_keyword_chars=_MAX_KEYWORD_CHARS,
                problem=problem,
            )
            run = await self._runner.run(
                LLMTask.QUESTION_ANSWER, prompt, question_answer_schema(), request_id=request.generation_id
            )
            answer = unescape_data(run.data["answer"]).strip()
            keywords = clean_keywords(run.data["keywords"])
            problem = _problem(answer, keywords)
            logger.info(
                "question_answer generationId=%s questionId=%s attempt=%d chars=%d keywords=%d problem=%s",
                request.generation_id,
                request.question_id,
                attempt,
                len(answer),
                len(keywords),
                problem,
            )
            if problem is None:
                return QuestionAnswerResponse(answer=answer, keywords=keywords)
        raise AppError(ErrorCode.LLM_SCHEMA_VIOLATION, f"쓸 수 있는 답안을 만들지 못했다: {problem}")


def clean_keywords(values: Sequence[str]) -> list[str]:
    """너무 길거나 비었거나 겹치는 키워드를 빼고 앞에서부터 상한까지 남긴다."""
    unique: dict[str, str] = {}
    for value in values:
        keyword = unescape_data(value).strip()
        key = norm_for_match(keyword).casefold()
        if key and len(keyword) <= _MAX_KEYWORD_CHARS:
            unique.setdefault(key, keyword)
    return list(unique.values())[:_MAX_KEYWORDS]


def _problem(answer: str, keywords: Sequence[str]) -> str | None:
    if not answer:
        return "답안이 비어 있음"
    if len(answer) > _MAX_ANSWER_CHARS:
        return f"답안이 {_MAX_ANSWER_CHARS}자를 넘음"
    # 화면이 첫 문단을 요약 상자에 보여 주므로 제목·목록·코드·표로 시작하면 안 된다.
    if answer.startswith(("#", "- ", "* ", "```", "|")):
        return "첫 문단이 요약 문장이 아님"
    if not keywords:
        return f"{_MAX_KEYWORD_CHARS}자 이내의 키워드가 없음"
    return None
