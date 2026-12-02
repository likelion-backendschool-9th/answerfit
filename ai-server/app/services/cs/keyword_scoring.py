"""필수 키워드 일치를 확인하고 관찰 수준으로 바꾼다. LLM·IO 없는 순수 함수만 둔다."""

from collections.abc import Mapping, Sequence
from dataclasses import dataclass
from fractions import Fraction
from typing import Any

from app.domain.evidence import evidence_found
from app.domain.text import norm_for_match, normalize_terms, unescape_data

# 키워드 비율로 코드가 계산하는 능력단위 (cs.json _keyword_scoring)
KEYWORD_UNIT = "U2"


@dataclass(frozen=True)
class KeywordMatch:
    """ratio는 퍼센트다."""

    matched: tuple[str, ...]
    missing: tuple[str, ...]
    ratio: Fraction


def keyword_ids(keywords: Sequence[str]) -> dict[str, str]:
    """키워드에는 괄호 같은 문자가 있어 스키마 속성 이름으로 K1, K2, …를 쓴다."""
    return {f"K{index}": keyword for index, keyword in enumerate(keywords, 1)}


def match_keywords(
    keywords: Mapping[str, str], checked: Mapping[str, Mapping[str, Any]], answer: str, glossary: Mapping[str, str]
) -> KeywordMatch:
    """일치했다고 해도 인용이 답변에 없으면 빠진 것으로 본다. answer는 용어를 정규화한 답변이다."""
    matched, missing = [], []
    for key, keyword in keywords.items():
        evidence = normalize_terms(unescape_data(checked[key]["evidence"]), glossary)
        is_matched = checked[key]["matched"] and evidence_found(evidence, [answer])
        (matched if is_matched else missing).append(keyword)
    return KeywordMatch(tuple(matched), tuple(missing), Fraction(len(matched) * 100, len(keywords)))


def observed_from_ratio(ratio: Fraction, table: Sequence[tuple[int, str]]) -> str:
    """table은 [기준 퍼센트, 관찰 수준]의 내림차순이고 마지막 기준은 0이다."""
    return next(level for threshold, level in table if ratio >= threshold)


def mentions_any(text: str, keywords: Sequence[str]) -> bool:
    target = norm_for_match(text).casefold()
    return any(key in target for keyword in keywords if (key := norm_for_match(keyword).casefold()))


def unspoken(keywords: Sequence[str], answers: Sequence[str]) -> tuple[str, ...]:
    """답변에 글자 그대로 나오지 않은 키워드."""
    return tuple(keyword for keyword in keywords if not any(mentions_any(answer, [keyword]) for answer in answers))
