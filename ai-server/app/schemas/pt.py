"""PT 면접 요청·응답. 발표가 메인 질문, 질의응답이 그 꼬리질문이다."""

from pydantic import Field

from app.schemas.base import CamelModel, LlmMeta, RequestIdModel
from app.schemas.threads import RubricMeta, ThreadEvaluationRequest


class Article(CamelModel):
    """기사 원문은 받지 않는다. 약관상 제목과 요약만 보낸다."""

    title: str = Field(min_length=1, max_length=300)
    summary: str = Field(max_length=2000)
    press: str = Field(default="", max_length=100)


class PtQuestionSetRequest(RequestIdModel):
    """presentation은 발표 녹화를 글로 바꾼 것이다. 말하지 않았으면 빈 글이다."""

    article: Article
    presentation: str = Field(max_length=20_000)
    memo: str = Field(default="", max_length=5_000)
    question_count: int = Field(ge=1, le=8)


class PtQuestion(CamelModel):
    text: str
    target_unit_id: str
    intent: str


class PtQuestionSetResponse(RequestIdModel):
    """presentation_meta는 발표 스레드의 목표다. Spring이 발표 문항에 저장했다가 판정 때 다시 보낸다."""

    questions: list[PtQuestion]
    presentation_meta: RubricMeta
    llm: LlmMeta


class PtThreadRequest(ThreadEvaluationRequest):
    article: Article
    memo: str = Field(default="", max_length=5_000)
