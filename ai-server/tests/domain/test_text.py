import pytest

from app.domain.text import josa, norm_for_match, normalize_terms


def test_norm_for_match_ignores_spaces_and_punctuation() -> None:
    assert norm_for_match('“N+1”이, 원인 - "맞습니다".') == "N+1이원인맞습니다"


@pytest.mark.parametrize(
    ("text", "expected"),
    [
        ("스프링 부트와 제이피에이를 썼습니다", "Spring Boot와 JPA를 썼습니다"),
        ("뮤택스로 막았습니다", "뮤텍스로 막았습니다"),
        ("레디스를 썼습니다", "레디스를 썼습니다"),
    ],
)
def test_normalize_terms_changes_only_glossary_terms(text: str, expected: str) -> None:
    glossary = {"스프링 부트": "Spring Boot", "제이피에이": "JPA", "뮤택스": "뮤텍스"}
    once = normalize_terms(text, glossary)
    assert once == expected
    assert normalize_terms(once, glossary) == once


def test_normalize_terms_prefers_longer_terms_and_does_not_chain() -> None:
    assert normalize_terms("스프링 부트 스프링", {"스프링": "부트", "스프링 부트": "Spring Boot"}) == "Spring Boot 부트"
    assert normalize_terms("그대로", {}) == "그대로"


def test_josa() -> None:
    assert josa("답변") == "답변은"
    assert josa("대화") == "대화는"
    assert josa("API", "이/가") == "API이"
