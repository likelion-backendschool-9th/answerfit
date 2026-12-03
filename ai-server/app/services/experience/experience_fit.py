"""경험 면접의 경험 적합도: 답변에 쓴 경험이 질문에 맞았는지와 더 맞는 등록 경험(#140). 점수에 넣지 않는다."""

import asyncio
import logging
import re

from app.core.errors import AppError, ErrorCode
from app.core.providers import LLMTask
from app.domain.evidence import evidence_found
from app.domain.feedback import has_score_words, remove_sentences
from app.domain.text import unescape_data
from app.enums import CompanyType, FitLevel, InterviewType
from app.prompts.experience import NO_EXPERIENCE, experience_fit_prompt, experience_fit_schema
from app.rubrics.registry import RubricRegistry
from app.schemas.experience import ExperienceFitRequest, ExperienceFitResponse
from app.services.experience.question_generator import experience_text
from app.services.llm_runner import LLMRunner

logger = logging.getLogger(__name__)

# 답변과 등록 경험이 다른 것을 거짓말로 단정하는 표현
_ACCUSING = re.compile(r"거짓|허위|속였|속이|지어낸|부풀린")


def _is_bad(text: str) -> bool:
    return has_score_words(text) or _ACCUSING.search(text) is not None


class ExperienceFitJudge:
    def __init__(self, runner: LLMRunner, rubrics: RubricRegistry, timeout_s: float) -> None:
        self._runner = runner
        self._rubrics = rubrics
        self._timeout_s = timeout_s

    async def judge(self, request: ExperienceFitRequest) -> ExperienceFitResponse:
        # 적합도 규칙은 사기업 경험 면접 기준에만 있다.
        if request.company_type is not CompanyType.PRIVATE:
            raise AppError(ErrorCode.INVALID_INPUT, "경험 적합도는 사기업 경험 면접만 판정한다")
        try:
            async with asyncio.timeout(self._timeout_s):
                return await self._judge(request)
        except TimeoutError as exc:
            logger.warning("exp_fit_timeout requestId=%s", request.request_id)
            raise AppError(ErrorCode.LLM_TIMEOUT, "경험 적합도 판정 시간이 초과되었다") from exc

    async def _judge(self, request: ExperienceFitRequest) -> ExperienceFitResponse:
        bundle = self._rubrics.get(InterviewType.EXPERIENCE, request.company_type)
        texts = {item.experience_id: experience_text(item) for item in request.experiences}
        if len(texts) != len(request.experiences):
            raise AppError(ErrorCode.INVALID_INPUT, "experienceId가 중복되었다")
        thread = request.thread
        conversation = [(turn.kind, turn.text, turn.answer_text) for turn in thread.turns]
        prompt = experience_fit_prompt(bundle, conversation, list(texts.items()), thread.intent)
        run = await self._runner.run(
            LLMTask.EXPERIENCE_FIT, prompt, experience_fit_schema(texts), request_id=str(request.request_id)
        )
        data = run.data
        warnings: list[str] = []

        used = _known_id(data["used_experience_id"], texts)
        answers = [turn.answer_text for turn in thread.turns]
        if used is not None and not evidence_found(unescape_data(data["used_answer_quote"]), answers):
            # 답변과 등록 경험을 확실히 잇지 못하면 사용 경험을 미확인으로 둔다.
            used = None
            warnings.append("USED_QUOTE_NOT_FOUND")

        recommended = _known_id(data["recommended_experience_id"], texts)
        if recommended is not None:
            quote = unescape_data(data["recommended_experience_quote"])
            if not evidence_found(quote, [texts[recommended]]):
                recommended = None
                warnings.append("RECOMMENDED_QUOTE_NOT_FOUND")
            elif recommended == used:
                recommended = None
                warnings.append("RECOMMENDED_IS_USED")

        fit_comment = remove_sentences(unescape_data(data["fit_comment"]).strip(), _is_bad)
        mismatch_comment = remove_sentences(unescape_data(data["mismatch_comment"]).strip(), _is_bad)
        if data["recommended_experience_id"] != NO_EXPERIENCE and recommended is None:
            # 코멘트가 취소된 추천 경험을 권할 수 있어 함께 지운다.
            fit_comment = ""
        if used is None:
            mismatch_comment = ""

        logger.info(
            "exp_fit requestId=%s questionId=%s used=%s recommended=%s warnings=%s",
            request.request_id,
            thread.main_question_id,
            used,
            recommended,
            warnings,
        )
        return ExperienceFitResponse(
            request_id=request.request_id,
            main_question_id=thread.main_question_id,
            used_experience_id=used,
            fit_level=FitLevel(data["fit_level"]) if used is not None else None,
            recommended_experience_id=recommended,
            fit_comment=fit_comment,
            mismatch_comment=mismatch_comment,
            warnings=warnings,
            llm=run.meta,
        )


def _known_id(value: str, texts: dict[int, str]) -> int | None:
    """요청에 보낸 경험 ID만 받는다. 스키마 enum을 벗어난 값도 NONE으로 본다."""
    return int(value) if value != NO_EXPERIENCE and value.isdigit() and int(value) in texts else None
