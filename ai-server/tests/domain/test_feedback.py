import pytest

from app.domain.feedback import has_score_words, remove_sentences


@pytest.mark.parametrize(
    "text", ["85점입니다", "85 점", "탁월했습니다", "우수", "보통 수준", "미흡 등급", "등급은 보통", "기준미달"]
)
def test_score_words(text: str) -> None:
    assert has_score_words(text)


@pytest.mark.parametrize(
    "text",
    [
        "성과를 수치로 제시해 보세요",
        "관점이 좋습니다",
        "p95를 3초에서 0.4초로 줄인 점",
        "보통은 로그부터 봅니다",
        "설명이 미흡합니다",
    ],
)
def test_plain_feedback(text: str) -> None:
    assert not has_score_words(text)


def test_removes_only_score_sentences() -> None:
    assert (
        remove_sentences("좋습니다. 85점입니다! 이어서 말해 보세요.", has_score_words)
        == "좋습니다. 이어서 말해 보세요."
    )
    assert remove_sentences("우수합니다.", has_score_words) == ""


def test_keeps_markdown_paragraphs_when_removing() -> None:
    text = "**구조**가 좋습니다. 85점입니다.\n\n수치를 더해 보세요."
    assert remove_sentences(text, has_score_words) == "**구조**가 좋습니다.\n\n수치를 더해 보세요."
    assert remove_sentences("85점입니다.\n\n수치를 더해 보세요.", has_score_words) == "수치를 더해 보세요."
