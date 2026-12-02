"""경험과 인성 면접이 함께 쓰는 대화 요청·응답."""

from pydantic import Field

from app.enums import AnswerBasis, CompanyType, FollowUpType, ObservedLevel, PrecheckResult, QuestionKind
from app.schemas.base import CamelModel, LlmMeta, RequestIdModel
from app.schemas.judgment import DeliveryJudgment, EvidenceFlag
from app.schemas.scoring import ScoreStatus, ThreadScores


class RubricMeta(CamelModel):
    """질문 생성 때 정한 목표. Spring이 저장했다가 다시 보낸다."""

    target_unit_ids: list[str] = Field(min_length=1)
    target_criteria_ids: list[str] = Field(min_length=1)


class MainQuestion(CamelModel):
    question_id: int
    rubric_meta: RubricMeta


class Turn(CamelModel):
    question_id: int
    kind: QuestionKind
    text: str
    answer_text: str


class TurnCheckRequest(RequestIdModel):
    """previous_turns는 같은 메인 질문의 턴만 담는다. follow_up_count는 현재 턴까지 나간 꼬리질문 수다."""

    company_type: CompanyType
    main_question: MainQuestion
    current_turn: Turn
    previous_turns: list[Turn] = []
    follow_up_count: int = Field(ge=0)
    stt_retry_count: int = Field(ge=0)
    asked_probe_ids: list[str] = []


class FollowUp(CamelModel):
    """준거와 이어지지 않는 꼬리질문이면 target_criterion_id가 None이다."""

    type: FollowUpType
    probe_id: str
    target_criterion_id: str | None
    text: str


class JudgedTurn(Turn):
    """precheck는 턴 점검 결과, probe_id는 그 턴이 꼬리질문일 때의 템플릿 ID다."""

    precheck: PrecheckResult
    probe_id: str | None = None


class Thread(CamelModel):
    main_question_id: int
    intent: str
    rubric_meta: RubricMeta
    turns: list[JudgedTurn] = Field(min_length=1)


class CriterionJudgment(CamelModel):
    """original_observed는 코드가 고치기 전의 LLM 판정이다."""

    criterion_id: str
    unit_id: str
    observed: ObservedLevel
    original_observed: ObservedLevel
    basis: AnswerBasis
    evidence: str
    evidence_flag: EvidenceFlag | None
    reasoning: str


class Feedback(CamelModel):
    summary: str
    strengths: list[str]
    improvements: list[str]
    question_intent: str
    better_answer_direction: str
    study_keywords: list[str]
    not_verified: list[str]


class ThreadEvaluationRequest(RequestIdModel):
    company_type: CompanyType
    thread: Thread


class ThreadEvaluationResponse(RequestIdModel):
    """LLM을 부르지 않은 스레드는 criteria와 delivery가 비고 llm이 None이다."""

    main_question_id: int
    rubric_version: str
    status: ScoreStatus
    criteria: list[CriterionJudgment]
    delivery: list[DeliveryJudgment]
    scores: ThreadScores
    feedback: Feedback
    blind_violations: list[str]
    warnings: list[str]
    llm: LlmMeta | None
