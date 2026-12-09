"""피드백 문장에 점수·등급이나 성향을 단정하는 표현이 있는지 본다."""

import re
from collections.abc import Callable

# 보통·미흡은 일상 표현으로도 쓰여 등급으로 쓰일 때만 잡는다.
_SCORE_WORDS = re.compile(r"\d+\s*점|탁월|우수|기준\s*미달|(보통|미흡)\s*(수준|등급)|등급[은이]?\s*(보통|미흡)")

# 사람의 성향을 단정하는 표현. "팀원 한 사람"처럼 사람을 세는 말은 걸리지 않는다.
_TRAIT_WORDS = re.compile(r"내향적|외향적|성격이|성향이|[가-힣]한\s*사람(입니다|이에요|으로\s*보|인\s*것|이라)")


def has_score_words(text: str) -> bool:
    return _SCORE_WORDS.search(text) is not None


def has_trait_words(text: str) -> bool:
    return _TRAIT_WORDS.search(text) is not None


def remove_sentences(text: str, is_bad: Callable[[str], bool]) -> str:
    """쓰면 안 되는 표현이 든 문장만 지운다. 모두 지워지면 빈 문자열이다.

    Markdown 문단이 이어 붙지 않게 문장 사이 공백을 그대로 두고, 지운 문장 앞뒤 중 줄바꿈이 많은 쪽을 남긴다.
    """
    parts = re.split(r"(?<=[.!?])(\s+)", text)
    kept, gap = "", ""
    for sentence, after in zip(parts[::2], [*parts[1::2], ""], strict=True):
        if is_bad(sentence):
            gap = max(gap, after, key=lambda space: space.count("\n"))
            continue
        kept += (gap if kept else "") + sentence
        gap = after
    return kept
