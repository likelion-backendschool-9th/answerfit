import pytest

from app.domain.precheck import PrecheckConfig, precheck
from app.enums import CompanyType, InterviewType, PrecheckResult, QuestionKind
from app.rubrics.loader import load_bundles

CFG = load_bundles()[InterviewType.EXPERIENCE, CompanyType.PRIVATE].precheck
EXPERIENCE, CS = InterviewType.EXPERIENCE, InterviewType.CS
MAIN, FOLLOW_UP = QuestionKind.MAIN, QuestionKind.FOLLOW_UP


@pytest.mark.parametrize(
    ("answer", "kind", "interview_type", "expected"),
    [
        ("", MAIN, EXPERIENCE, "EVASIVE"),
        (" ... ", FOLLOW_UP, EXPERIENCE, "EVASIVE"),
        ("다섯 명이었습니다", FOLLOW_UP, EXPERIENCE, "VALID"),
        ("다섯 명이었습니다", MAIN, EXPERIENCE, "EVASIVE"),
        ("문제가 없습니다 그래서 바로 배포를 진행했습니다 이후 확인했습니다", MAIN, EXPERIENCE, "VALID"),
        ("문제가 없습니다", FOLLOW_UP, EXPERIENCE, "VALID"),
        ("없습니다", MAIN, EXPERIENCE, "NO_EXPERIENCE"),
        ("없습니다.", FOLLOW_UP, InterviewType.PERSONALITY, "NO_EXPERIENCE"),
        ("못 했습니다", MAIN, EXPERIENCE, "NO_EXPERIENCE"),
        ("없습니다", MAIN, CS, "EVASIVE"),
        ("못 했습니다", FOLLOW_UP, CS, "EVASIVE"),
        ("그런 경험이 없습니다", MAIN, EXPERIENCE, "NO_EXPERIENCE"),
        ("그런 경험이 없습니다", MAIN, CS, "EVASIVE"),
        ("해 본 적이 없습니다", FOLLOW_UP, EXPERIENCE, "NO_EXPERIENCE"),
        ("경험이 없지는 않습니다", FOLLOW_UP, EXPERIENCE, "VALID"),
        ("경험이 없지는 않습니다 작년에 결제 모듈을 맡았습니다", MAIN, EXPERIENCE, "VALID"),
        ("시청해주셔서 감사합니다", MAIN, EXPERIENCE, "STT_NOISE"),
        ("감사합니다. 감사합니다.", FOLLOW_UP, EXPERIENCE, "STT_NOISE"),
        ("네 네 네", FOLLOW_UP, EXPERIENCE, "STT_NOISE"),
        ("네 네", FOLLOW_UP, EXPERIENCE, "VALID"),
        ("음 잘 모르겠습니다.", FOLLOW_UP, CS, "EVASIVE"),
        ("잘 모르겠어요", FOLLOW_UP, EXPERIENCE, "EVASIVE"),
        ("기억이 안 납니다", FOLLOW_UP, EXPERIENCE, "EVASIVE"),
        ("패스", FOLLOW_UP, EXPERIENCE, "EVASIVE"),
        ("원인을 모르겠습니다", FOLLOW_UP, EXPERIENCE, "VALID"),
    ],
)
def test_precheck(answer: str, kind: QuestionKind, interview_type: InterviewType, expected: str) -> None:
    assert precheck(answer, kind, CFG, interview_type) is PrecheckResult(expected)


@pytest.mark.parametrize("phrase", CFG.evasive_phrases)
def test_every_rubric_evasive_phrase_is_caught(phrase: str) -> None:
    assert precheck(phrase, FOLLOW_UP, CFG, CS) is PrecheckResult.EVASIVE


def test_main_length_boundary_ignores_spaces_and_punctuation() -> None:
    assert precheck("가 " * 19 + "...", MAIN, CFG, CS) is not PrecheckResult.VALID
    nineteen, twenty = "가나다라마바사아자차카타파하거너더러머", "가나다라마바사아자차카타파하거너더러머버"
    assert (len(nineteen), len(twenty), CFG.min_chars) == (19, 20, 20)
    assert precheck(nineteen + ", .", MAIN, CFG, CS) is PrecheckResult.EVASIVE
    assert precheck(twenty, MAIN, CFG, CS) is PrecheckResult.VALID


def test_min_chars_comes_from_config() -> None:
    assert precheck("세 글자", MAIN, PrecheckConfig(3, ()), CS) is PrecheckResult.VALID


def test_long_answers_skip_short_phrase_rules() -> None:
    long_tail = "이 문제를 해결하려고 로그를 먼저 확인했고 원인을 좁힌 다음 쿼리를 고쳐서 응답 시간을 줄였습니다"
    assert precheck("자막 제공 " + long_tail, MAIN, CFG, EXPERIENCE) is PrecheckResult.VALID
    assert precheck("관련 경험이 없었지만 " + long_tail, MAIN, CFG, EXPERIENCE) is PrecheckResult.VALID
