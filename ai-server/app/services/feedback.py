"""LLM이 쓴 피드백을 읽고 쓰면 안 되는 표현을 걸러 낸다."""

from collections.abc import Callable, Mapping
from typing import Any

from app.domain.feedback import has_score_words, remove_sentences
from app.domain.text import unescape_data
from app.schemas.base import CamelModel


def parse_feedback[T: CamelModel](model: type[T], raw: Mapping[str, Any]) -> T:
    return model.model_validate(
        {
            name: unescape_data(value).strip() if isinstance(value, str) else [unescape_data(item) for item in value]
            for name, value in raw.items()
        }
    )


def bad_fields(feedback: CamelModel, is_bad: Callable[[str], bool] = has_score_words) -> list[str]:
    """쓰면 안 되는 표현이 든 필드."""
    return [
        name
        for name, value in feedback.model_dump().items()
        if any(is_bad(text) for text in ([value] if isinstance(value, str) else value))
    ]


def clean_feedback[T: CamelModel](feedback: T, is_bad: Callable[[str], bool] = has_score_words) -> tuple[T, list[str]]:
    """쓰면 안 되는 표현이 남은 문장을 지우고 어느 필드에서 지웠는지 알린다."""
    update: dict[str, Any] = {}
    bad = bad_fields(feedback, is_bad)
    for name in bad:
        value = getattr(feedback, name)
        if isinstance(value, str):
            update[name] = remove_sentences(value, is_bad)
        else:
            update[name] = [text for item in value if (text := remove_sentences(item, is_bad))]
    return feedback.model_copy(update=update), [f"FEEDBACK_SENTENCE_REMOVED:{name}" for name in bad]
