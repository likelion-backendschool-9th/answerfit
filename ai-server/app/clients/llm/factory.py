"""작업에 쓰는 제공자의 클라이언트만 만든다."""

from collections.abc import Mapping

from app.clients.llm.anthropic_client import AnthropicClient
from app.clients.llm.base import LLMClient
from app.clients.llm.openai_client import OpenAIClient
from app.core.providers import LLMProvider, LLMTask, ModelSpec, api_key
from app.core.settings import Settings


def build_clients(settings: Settings, task_models: Mapping[LLMTask, ModelSpec]) -> dict[LLMProvider, LLMClient]:
    classes = {LLMProvider.OPENAI: OpenAIClient, LLMProvider.ANTHROPIC: AnthropicClient}
    used = {spec.provider for spec in task_models.values()}
    return {provider: classes[provider](api_key(settings, provider).get_secret_value()) for provider in used}
