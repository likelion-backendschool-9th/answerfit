"""PT 면접 요청·응답. 발표가 메인 질문, 질의응답이 그 꼬리질문이다.

사기업은 기사(article)로, 공기업은 NCS 발표과제(task_id)로 과제를 정한다.
"""

from typing import Literal, Self

from pydantic import Field, model_validator

from app.enums import CompanyType
from app.schemas.base import CamelModel, LlmMeta, RequestIdModel
from app.schemas.threads import RubricMeta, ThreadEvaluationRequest

# 발표 제한 시간. 준비 20분·발표 6분은 사기업·공기업이 같다(docs/backend/interview/pt.md).
PRESENTATION_LIMIT_SECONDS = 360


class Article(CamelModel):
    """기사 원문은 받지 않는다. 약관상 제목과 요약만 보낸다. 공기업은 과제 제목·지시문·직무를 담는다."""

    title: str = Field(min_length=1, max_length=300)
    summary: str = Field(max_length=2000)
    press: str = Field(default="", max_length=100)


class _PublicTask(CamelModel):
    """공기업은 과제 ID가 있어야 한다. presentation_seconds는 발표에 실제로 쓴 시간이다."""

    task_id: str | None = Field(default=None, max_length=30)
    presentation_seconds: int = Field(default=0, ge=0, le=3600)

    def _require_task(self, company_type: CompanyType) -> None:
        if company_type is CompanyType.PUBLIC and not self.task_id:
            raise ValueError("공기업 PT는 taskId가 있어야 한다")


class PtQuestionSetRequest(RequestIdModel, _PublicTask):
    """presentation은 발표 녹화를 글로 바꾼 것이다. 말하지 않았으면 빈 글이다."""

    company_type: CompanyType = CompanyType.PRIVATE
    article: Article
    presentation: str = Field(max_length=20_000)
    memo: str = Field(default="", max_length=5_000)
    question_count: int = Field(ge=1, le=8)

    @model_validator(mode="after")
    def check_task(self) -> Self:
        self._require_task(self.company_type)
        return self


class PtQuestion(CamelModel):
    """target_criterion_id는 공기업 질문이 확인하려는 평가준거다. 일반 질문이거나 사기업이면 None이다."""

    text: str
    target_unit_id: str
    intent: str
    target_criterion_id: str | None = None


class PtQuestionSetResponse(RequestIdModel):
    """presentation_meta는 발표 스레드의 목표다. Spring이 발표 문항에 저장했다가 판정 때 다시 보낸다."""

    questions: list[PtQuestion]
    presentation_meta: RubricMeta
    llm: LlmMeta


class PtThreadRequest(ThreadEvaluationRequest, _PublicTask):
    article: Article
    memo: str = Field(default="", max_length=5_000)

    @model_validator(mode="after")
    def check_task(self) -> Self:
        self._require_task(self.company_type)
        return self


class PtTask(CamelModel):
    """공기업 발표과제. artifact는 메모에 꼭 적어야 하는 산출물(코드·도식)이다."""

    task_id: str
    track: str
    title: str
    instruction: str
    background: str
    artifact: Literal["none", "code", "diagram"]


class PtTaskListRequest(RequestIdModel):
    """다른 내부 API처럼 요청 ID를 받아 로그와 응답을 잇는다."""


class PtTaskList(RequestIdModel):
    tasks: list[PtTask]
