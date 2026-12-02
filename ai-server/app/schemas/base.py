"""요청·응답 모델의 공통 베이스와 함께 쓰는 모델. 외부 JSON은 camelCase, 속성은 snake_case로 둔다."""

from uuid import UUID

from pydantic import BaseModel, ConfigDict
from pydantic.alias_generators import to_camel


class CamelModel(BaseModel):
    # 검증 오류 메시지로 답변 원문이 로그에 남지 않게 입력값을 숨긴다.
    model_config = ConfigDict(
        alias_generator=to_camel, populate_by_name=True, hide_input_in_errors=True, allow_inf_nan=False
    )


class RequestIdModel(CamelModel):
    """Spring이 만든 requestId를 응답에 그대로 돌려준다."""

    request_id: UUID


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
