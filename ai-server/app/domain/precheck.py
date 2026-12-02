"""LLM 호출 전에 규칙으로 거르는 답변 사전 검사."""

import re
from dataclasses import dataclass

from app.domain.text import compact, strip_punct
from app.enums import InterviewType, PrecheckResult, QuestionKind

# 이보다 긴 발화는 환각·경험 없음 문구가 섞여 있어도 LLM이 판정한다.
_SHORT_ANSWER_CHARS = 40
_REPEATED_WORDS = 3

# STT가 무음 구간에서 만들어내는 대표 환각 문구
_STT_HALLUCINATIONS = (
    "시청해주셔서감사합니다",
    "구독과좋아요",
    "다음영상에서만나요",
    "자막제공",
    "자막by",
    "MBC뉴스",
    "끝까지시청해주셔서",
)
_THANKS_ONLY = re.compile(r"(감사합니다)+")
_NO_EXP = re.compile(r"(경험|경력)(이|은|도|가)?(전혀|아직|딱히)?없|(해|해본|해\s?본|한)적(이|은|도)?(전혀|아직)?없")
_DOUBLE_NEG = re.compile(r"없지(는|도|만은)?않|없진않|없는건아니")
_EVASIVE = re.compile(
    r"^(음|어|저|그|아)*(잘|솔직히|죄송하지만|죄송합니다)?"
    r"(모르겠(습니다|어요|네요|다)|모릅니다|몰라요"
    r"|기억이(잘)?(안나(요|네요|ㅂ니다)?|나지않(습니다|아요|네요))|기억나지않(습니다|아요|네요)"
    r"|생각나지않(습니다|아요|네요)|생각이안나(요|네요)"
    r"|패스(할게요|하겠습니다|요)?|넘어가(겠습니다|주세요|도될까요|면안될까요)"
    r"|답변(하기|드리기)어렵(습니다|네요))$"
)
# 회피 표현 중 경험·인성에서는 "경험 없음"으로 보는 문장
_NO_EXPERIENCE_PHRASES = {"없습니다", "못했습니다"}


@dataclass(frozen=True)
class PrecheckConfig:
    min_chars: int
    evasive_phrases: tuple[str, ...]


def precheck(answer_raw: str, kind: QuestionKind, cfg: PrecheckConfig, interview_type: InterviewType) -> PrecheckResult:
    text = _normalize(answer_raw)
    has_experience_type = interview_type in (InterviewType.EXPERIENCE, InterviewType.PERSONALITY)
    no_experience = PrecheckResult.NO_EXPERIENCE if has_experience_type else PrecheckResult.EVASIVE
    is_short = len(text) < _SHORT_ANSWER_CHARS

    if not text:
        return PrecheckResult.EVASIVE
    if is_short and _is_stt_noise(answer_raw, text):
        return PrecheckResult.STT_NOISE
    if is_short and _NO_EXP.search(text) and not _DOUBLE_NEG.search(text):
        return no_experience
    if text in _NO_EXPERIENCE_PHRASES:
        return no_experience
    # "문제가 없습니다"처럼 일부만 겹치는 답을 거르지 않도록 전체가 같을 때만 회피로 본다.
    if _EVASIVE.match(text) or text in {_normalize(phrase) for phrase in cfg.evasive_phrases}:
        return PrecheckResult.EVASIVE
    if kind is QuestionKind.MAIN and len(text) < cfg.min_chars:
        return PrecheckResult.EVASIVE
    return PrecheckResult.VALID


def _normalize(text: str) -> str:
    return strip_punct(compact(text))


def _is_stt_noise(answer_raw: str, text: str) -> bool:
    if any(phrase in text for phrase in _STT_HALLUCINATIONS) or _THANKS_ONLY.fullmatch(text):
        return True
    words = [word for word in strip_punct(answer_raw).split() if word]
    return len(words) >= _REPEATED_WORDS and len(set(words)) == 1
