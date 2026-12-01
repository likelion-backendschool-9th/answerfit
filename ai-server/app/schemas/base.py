"""요청·응답 모델의 공통 베이스. 외부 JSON은 camelCase, 속성은 snake_case로 둔다."""

from pydantic import BaseModel, ConfigDict
from pydantic.alias_generators import to_camel


class CamelModel(BaseModel):
    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True)


class LlmMeta(CamelModel):
    """LLM을 부른 응답에 싣는 메타. 평가 기준을 쓰지 않는 작업은 rubric_version이 None이다."""

    provider: str
    model: str
    prompt_id: str
    prompt_version: str
    prompt_hash: str
    rubric_version: str | None
    input_tokens: int
    output_tokens: int
    latency_ms: int


class ErrorResponse(CamelModel):
    code: str
    message: str
    request_id: str | None


class HealthResponse(CamelModel):
    status: str
    config_loaded: bool
