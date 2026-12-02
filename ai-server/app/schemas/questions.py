"""문제은행 답안 생성 요청·응답. 필드는 Spring QuestionAnswerGenerator와 같다."""

from typing import Annotated, Literal

from pydantic import StringConstraints

from app.schemas.base import CamelModel

NonBlank = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1)]


class QuestionAnswerRequest(CamelModel):
    """generation_id는 Spring이 재시도에도 같게 보내는 값이라 requestId 대신 쓴다."""

    generation_id: NonBlank
    question_id: int
    input_revision: int
    major: Literal["CS", "PERSONALITY"]
    category_id: int | None = None
    content: NonBlank
    hint: str | None = None


class QuestionAnswerResponse(CamelModel):
    """answer의 첫 문단은 요약이고 빈 줄 뒤가 본문이다. keywords는 중요한 순서다."""

    answer: str
    keywords: list[str]
