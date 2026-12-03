"""Spring·DB와 값을 공유하는 공통 enum."""

from enum import StrEnum


class InterviewType(StrEnum):
    EXPERIENCE = "EXPERIENCE"
    CS = "CS"
    PERSONALITY = "PERSONALITY"
    PT = "PT"


class CompanyType(StrEnum):
    PRIVATE = "PRIVATE"
    PUBLIC = "PUBLIC"


class DocType(StrEnum):
    COVER_LETTER = "COVER_LETTER"
    PORTFOLIO = "PORTFOLIO"
    JOB_DESCRIPTION = "JOB_DESCRIPTION"


class ClaimType(StrEnum):
    """경험 질문의 근거가 된 서류 문장의 성격."""

    TECHNICAL = "TECHNICAL"
    COLLABORATION = "COLLABORATION"


class QuestionKind(StrEnum):
    MAIN = "MAIN"
    FOLLOW_UP = "FOLLOW_UP"


class PrecheckResult(StrEnum):
    VALID = "VALID"
    EVASIVE = "EVASIVE"
    NO_EXPERIENCE = "NO_EXPERIENCE"
    STT_NOISE = "STT_NOISE"
    OFF_TOPIC = "OFF_TOPIC"


class NextAction(StrEnum):
    FOLLOW_UP = "FOLLOW_UP"
    NEXT_MAIN = "NEXT_MAIN"
    RETRY_STT = "RETRY_STT"


class FollowUpType(StrEnum):
    """PROBE는 경험·인성 중립 질문, SITUATIONAL은 인성 가정형, DEEPEN·SUPPLEMENT는 CS에서 쓴다."""

    PROBE = "PROBE"
    SITUATIONAL = "SITUATIONAL"
    DEEPEN = "DEEPEN"
    SUPPLEMENT = "SUPPLEMENT"


class AnswerBranch(StrEnum):
    """CS 답변의 정답 정도. 꼬리질문을 고르는 데 쓴다."""

    CORRECT = "CORRECT"
    PARTIAL = "PARTIAL"
    WRONG = "WRONG"


class ObservedLevel(StrEnum):
    """none은 기회가 있었는데 드러나지 않음(0점), not_observed는 기회가 없었음(계산 제외)이다."""

    FULL = "full"
    MOSTLY = "mostly"
    PARTIAL = "partial"
    NONE = "none"
    NOT_OBSERVED = "not_observed"


class FitLevel(StrEnum):
    """답변에 쓴 경험이 질문 의도에 맞는 정도(경험 적합도). 점수에 넣지 않는다."""

    GOOD = "GOOD"
    FAIR = "FAIR"
    POOR = "POOR"


class AnswerBasis(StrEnum):
    ACTUAL = "ACTUAL"
    HYPOTHETICAL = "HYPOTHETICAL"
