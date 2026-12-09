"""키가 있는 제공자의 클라이언트만 만든다."""

from collections.abc import Iterable

from app.clients.llm.anthropic_client import AnthropicClient
from app.clients.llm.base import LLMClient
from app.clients.llm.openai_client import OpenAIClient
from app.core.providers import LLMProvider, api_key, has_key
from app.core.settings import Settings


def build_clients(settings: Settings, providers: Iterable[LLMProvider]) -> dict[LLMProvider, LLMClient]:
    classes = {LLMProvider.OPENAI: OpenAIClient, LLMProvider.ANTHROPIC: AnthropicClient}
    return {
        provider: classes[provider](api_key(settings, provider).get_secret_value())
        for provider in providers
        if has_key(settings, provider)
    }
