"""CS 면접 요청·응답."""

from typing import Annotated

from pydantic import Field, StringConstraints

from app.enums import (
    AnswerBranch,
    CompanyType,
    FollowUpType,
    NextAction,
    ObservedLevel,
    PrecheckResult,
    QuestionKind,
)
from app.schemas.base import CamelModel, LlmMeta, RequestIdModel
from app.schemas.judgment import DeliveryJudgment, EvidenceFlag
from app.schemas.scoring import ScoreStatus, ThreadScores

NonBlank = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1)]


class StoredEmbedding(CamelModel):
    model: str
    vector: list[float] = Field(min_length=1)


class CsMainQuestion(CamelModel):
    """model_answer_embedding이 없거나 모델이 다르면 모범답안을 다시 임베딩한다."""

    question_id: int
    text: str
    category: str
    model_answer: NonBlank
    keywords: list[NonBlank] = Field(min_length=1)
    model_answer_embedding: StoredEmbedding | None = None


class CsTurn(CamelModel):
    question_id: int
    kind: QuestionKind
    text: str
    answer_text: str


class CsTurnEvaluationRequest(RequestIdModel):
    """previous_turns는 같은 메인 질문의 턴만 담는다. follow_up_count는 현재 턴까지 나간 꼬리질문 수다."""

    company_type: CompanyType
    main_question: CsMainQuestion
    current_turn: CsTurn
    previous_turns: list[CsTurn] = []
    follow_up_count: int = Field(ge=0)
    supplement_used: bool
    stt_retry_count: int = Field(ge=0)


class CsCriterionJudgment(CamelModel):
    """코드가 계산한 준거는 original_observed가 None이다."""

    criterion_id: str
    observed: ObservedLevel
    original_observed: ObservedLevel | None
    evidence: str
    evidence_flag: EvidenceFlag | None
    reasoning: str


class KeywordResult(CamelModel):
    matched: list[str]
    missing: list[str]
    ratio: float


class CsJudgment(CamelModel):
    """키워드와 전달력은 메인 턴에서만 판정한다. 꼬리 턴은 keywords가 None이고 delivery가 비어 있다."""

    criteria: list[CsCriterionJudgment]
    keywords: KeywordResult | None
    delivery: list[DeliveryJudgment]
    misconceptions: list[str]
    off_topic: bool


class Similarity(CamelModel):
    value: float
    model: str


class CsFollowUp(CamelModel):
    type: FollowUpType
    text: str
    intent: str
    target_criteria_ids: list[str]


class CsTurnEvaluationResponse(RequestIdModel):
    """사전 검사에 걸리면 LLM을 부르지 않아 judgment, branch, llm이 None이다."""

    precheck: PrecheckResult
    judgment: CsJudgment | None
    similarity: Similarity | None
    branch: AnswerBranch | None
    recommended_action: NextAction
    follow_up: CsFollowUp | None
    warnings: list[str]
    llm: LlmMeta | None


class CsJudgedTurn(CsTurn):
    """judgment는 턴 판정 응답의 값 그대로다. 사전 검사에 걸린 턴은 None이다."""

    follow_up_type: FollowUpType | None = None
    precheck: PrecheckResult
    judgment: CsJudgment | None = None
    similarity: float | None = None


class CsThread(CamelModel):
    main_question_id: int
    text: str
    category: NonBlank
    model_answer: NonBlank
    keywords: list[NonBlank] = Field(min_length=1)
    turns: list[CsJudgedTurn] = Field(min_length=1)


class CsThreadFeedbackRequest(RequestIdModel):
    company_type: CompanyType
    thread: CsThread


class MergedCriterion(CamelModel):
    """merged_from은 합친 판정들이다. 값이 두 수준 사이면 observed는 낮은 쪽이다."""

    criterion_id: str
    unit_id: str
    observed: ObservedLevel
    merged_from: list[ObservedLevel]


class ThreadKeywords(KeywordResult):
    """late_matched는 꼬리 답변에서 뒤늦게 말한 키워드로 점수에 넣지 않는다."""

    late_matched: list[str]


class CsFeedback(CamelModel):
    summary: str
    strengths: list[str]
    improvements: list[str]
    interviewer_tip: str
    better_answer_direction: str
    study_keywords: list[str]


class CsThreadFeedbackResponse(RequestIdModel):
    """LLM을 부르지 않은 스레드는 criteria가 비고 llm이 None이다."""

    main_question_id: int
    rubric_version: str
    status: ScoreStatus
    criteria: list[MergedCriterion]
    keywords: ThreadKeywords | None
    similarity: float | None
    scores: ThreadScores
    feedback: CsFeedback
    warnings: list[str]
    llm: LlmMeta | None
