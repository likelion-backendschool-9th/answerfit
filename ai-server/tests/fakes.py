"""네트워크 없이 쓰는 가짜 클라이언트와 테스트용 설정."""

import asyncio
from collections.abc import Iterable, Sequence

from pydantic import SecretStr

from app.clients.edge_speech import EdgeSpeechClient
from app.clients.embedding_client import EmbeddingResult
from app.clients.llm.base import LLMResult
from app.core.providers import EmbeddingProvider, EmbeddingSpec, LLMProvider, LLMTask, ModelSpec
from app.core.settings import Settings
from app.domain.schema_builder import StrictSchema

INTERNAL_TOKEN = "test-token"
SCHEMA: StrictSchema = {
    "name": "sample",
    "strict": True,
    "schema": {
        "type": "object",
        "additionalProperties": False,
        "required": ["evidence"],
        "properties": {"evidence": {"type": "string"}},
    },
}
TASK_MODELS = {task: ModelSpec(LLMProvider.OPENAI, "fake-model", "low", 800, 8) for task in LLMTask}
PROVIDER_MODELS = {LLMProvider.OPENAI: TASK_MODELS}
EMBEDDING = EmbeddingSpec(EmbeddingProvider.OPENAI, "fake-embedding")


def make_settings(openai_api_key: str = "sk-openai", anthropic_api_key: str = "sk-anthropic") -> Settings:
    return Settings(
        internal_token=SecretStr(INTERNAL_TOKEN),
        llm_max_concurrency=2,
        openai_api_key=SecretStr(openai_api_key),
        anthropic_api_key=SecretStr(anthropic_api_key),
        groq_api_key=SecretStr("groq-key"),
        tts_timeout_s=3,
        embedding_timeout_s=5,
    )


class FakeSpeechClient(EdgeSpeechClient):
    """Edge TTS 대신 정해 둔 mp3를 돌려준다. delay_s만큼 늦게 답한다."""

    def __init__(self, delay_s: float = 0) -> None:
        self.delay_s = delay_s
        self.calls: list[tuple[str, str, str | None]] = []

    async def synthesize(self, text: str, voice: str, rate: str | None = None) -> bytes:
        self.calls.append((text, voice, rate))
        await asyncio.sleep(self.delay_s)
        return b"MP3"


class FakeLLMClient:
    """정해 둔 결과를 순서대로 돌려준다. 예외를 넣으면 던진다."""

    def __init__(self, outcomes: Iterable[LLMResult | Exception]) -> None:
        self._outcomes = iter(outcomes)
        self.calls = 0
        self.prompts: list[tuple[str, str]] = []
        self.schemas: list[StrictSchema] = []

    async def generate_json(self, *, spec: ModelSpec, system: str, user: str, schema: StrictSchema) -> LLMResult:
        self.calls += 1
        self.prompts.append((system, user))
        self.schemas.append(schema)
        outcome = next(self._outcomes)
        if isinstance(outcome, Exception):
            raise outcome
        return outcome

    async def aclose(self) -> None:
        return None


class FakeEmbedder:
    """keyword가 든 글은 [1, 0], 아니면 [0, 1]로 임베딩한다. 예외를 넣으면 던지고, delay_s만큼 늦게 답한다."""

    def __init__(self, keyword: str = "트래픽", error: Exception | None = None, delay_s: float = 0) -> None:
        self._keyword = keyword
        self._error = error
        self._delay_s = delay_s
        self.calls: list[list[str]] = []

    async def embed(self, texts: Sequence[str]) -> EmbeddingResult:
        self.calls.append(list(texts))
        if self._delay_s:
            await asyncio.sleep(self._delay_s)
        if self._error is not None:
            raise self._error
        return EmbeddingResult(
            "fake-embedding", [[1.0, 0.0] if self._keyword in text else [0.0, 1.0] for text in texts]
        )
