"""텍스트 정규화와 STT 용어 치환."""

import re
from collections.abc import Mapping
from xml.sax.saxutils import escape, unescape


def compact(text: str) -> str:
    return "".join(text.split())


def strip_punct(text: str) -> str:
    return re.sub(r"[.,!?…~\"'·\-]", "", text)


def norm_for_match(text: str) -> str:
    """공백과 문장부호 차이를 무시하고 비교할 때 쓰는 형태."""
    return strip_punct(compact(text)).replace("“", "").replace("”", "")


def normalize_terms(text: str, glossary: Mapping[str, str]) -> str:
    """사전에 있는 표기만 바꾼다. 바꾼 결과를 다시 바꾸지 않도록 한 번에 치환한다."""
    if not glossary:
        return text
    # 긴 용어가 먼저 걸리게 한다.
    pattern = "|".join(re.escape(term) for term in sorted(glossary, key=len, reverse=True))
    return re.sub(pattern, lambda match: glossary[match.group()], text)


def escape_data(text: str) -> str:
    """사용자 글에 든 태그가 프롬프트의 데이터 태그를 닫지 못하게 한다."""
    return escape(text)


def unescape_data(text: str) -> str:
    """LLM이 escape_data 결과를 그대로 인용했을 때 원문 표기로 되돌린다."""
    return unescape(text)


def josa(word: str, pair: str = "은/는") -> str:
    """받침 유무로 조사를 붙인다. josa("답변")은 "답변은"이다."""
    first, second = pair.split("/")
    last = word[-1]
    has_final = "가" <= last <= "힣" and (ord(last) - 0xAC00) % 28
    if "가" <= last <= "힣" and not has_final:
        return word + second
    return word + first
