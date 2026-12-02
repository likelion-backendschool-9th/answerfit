"""환경 변수와 .env에서 읽는 설정. 키와 운영 값은 여기에만 둔다."""

from pydantic import Field, SecretStr, ValidationError
from pydantic_settings import BaseSettings, SettingsConfigDict

from app.core.errors import AppError, ErrorCode


class Settings(BaseSettings):
    # 검증 오류 메시지에 키 값이 찍히지 않게 입력값을 숨긴다.
    model_config = SettingsConfigDict(
        env_file=".env", env_file_encoding="utf-8", extra="ignore", hide_input_in_errors=True
    )

    internal_token: SecretStr = Field(min_length=1)
    llm_max_concurrency: int = Field(gt=0)
    openai_api_key: SecretStr = SecretStr("")
    anthropic_api_key: SecretStr = SecretStr("")

    # Spring이 30초에 끊으므로 그 전에 끝낸다.
    question_answer_timeout_s: float = Field(default=28, gt=0)
    # 대기와 재시도를 포함한 역량 추출 전체 시간. Spring은 125초를 기다린다.
    competency_timeout_s: float = Field(default=120, gt=0)


def load_settings() -> Settings:
    try:
        return Settings()  # pyright: ignore[reportCallIssue]
    except ValidationError as exc:
        fields = ", ".join(str(error["loc"][0]).upper() for error in exc.errors())
        raise AppError(ErrorCode.CONFIG_INVALID, f"설정값이 없거나 잘못되었다: {fields}") from exc
