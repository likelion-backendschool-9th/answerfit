"""환경 변수와 .env에서 읽는 설정. 키와 운영 값은 여기에만 둔다."""

from pydantic import Field, SecretStr, ValidationError
from pydantic_settings import BaseSettings, SettingsConfigDict

from app.core.errors import AppError, ErrorCode


class Settings(BaseSettings):
    # 검증 오류 메시지에 키 값이 찍히지 않게 입력값을 숨긴다.
    # 예시 파일을 그대로 복사해 `KEY=`로 비워 둔 값은 기본값을 쓴다(빈 모델 이름으로 STT가 실패했다).
    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
        hide_input_in_errors=True,
        env_ignore_empty=True,
    )

    document_url_hosts: str = ""

    internal_token: SecretStr = Field(min_length=1)
    llm_max_concurrency: int = Field(gt=0)
    openai_api_key: SecretStr = SecretStr("")
    anthropic_api_key: SecretStr = SecretStr("")
    # 시작할 때 쓸 LLM 제공자. 키가 없으면 키가 있는 제공자로 시작하고, 관리자가 화면에서 바꿀 수 있다.
    llm_provider: str = Field(default="anthropic", pattern=r"^(openai|anthropic)$")

    # 경험 질문 생성과 검증 (10_experience 3장)
    exp_document_max_chars: int = Field(default=15000, gt=0)
    exp_question_max_chars: int = Field(default=150, gt=0)
    exp_quote_min_chars: int = Field(default=10, gt=0)
    exp_duplicate_jaccard: float = Field(default=0.6, gt=0, le=1)
    exp_questions_per_experience: int = Field(default=2, gt=0)
    exp_extra_candidates: int = Field(default=2, ge=0)
    exp_max_regenerations: int = Field(default=2, ge=0)
    # 재생성과 대기를 포함한 질문 생성 전체 시간
    exp_question_set_timeout_s: float = Field(default=60, gt=0)
    # Spring이 30초에 끊으므로 그 전에 끝낸다.
    question_answer_timeout_s: float = Field(default=28, gt=0)
    # 피드백 재생성과 대기를 포함한 스레드 최종 판정 전체 시간
    thread_evaluation_timeout_s: float = Field(default=90, gt=0)
    # 공기업 PT 최종 판정은 발표와 질의응답 답변을 하나씩 판정한다. 질문 8개면 9번을
    # 배경 동시 호출 수(동시 호출의 절반)로 나눠 부르므로 90초로는 모자라다.
    # Spring 읽기 제한(250초)과 평가 작업 점유(300초)보다 짧게 둔다.
    public_pt_thread_evaluation_timeout_s: float = Field(default=240, gt=0)
    # 메인 질문 하나에 낼 꼬리질문과 STT 재요청 수 (10_experience 4-3)
    max_probes_per_main: int = Field(default=2, ge=0)
    max_stt_retries: int = Field(default=1, ge=0)
    # CS 꼬리질문 초안 길이 (20_cs 3-4)
    cs_draft_max_chars: int = Field(default=100, gt=0)
    # 임베딩이 늦어도 턴 응답을 붙잡지 않게 하는 시간
    cs_similarity_timeout_s: float = Field(default=8, gt=0)
    # 대기와 재시도를 포함한 역량 추출 전체 시간. Spring은 125초를 기다린다.
    competency_timeout_s: float = Field(default=120, gt=0)

    # 비우면 서버는 뜨고 STT만 503 SPEECH_NOT_CONFIGURED를 돌려준다.
    groq_api_key: SecretStr = SecretStr("")
    groq_stt_model: str = "whisper-large-v3"
    # TTS(Edge)에 쓸 수 있는 음성 이름. 목록은 쉼표로 구분한다. Spring의 tts-voice 설정과 맞춘다.
    tts_voices: str = "ko-KR-SunHiNeural,ko-KR-InJoonNeural"
    stt_content_types: str = "audio/webm,video/webm,audio/ogg,audio/wav,audio/mpeg,audio/flac"
    audio_max_bytes: int = Field(default=25 * 1024 * 1024, gt=0)
    audio_fetch_timeout_s: float = Field(default=5, gt=0)
    # 다운로드를 포함한 STT 전체 시간
    stt_timeout_s: float = Field(default=10, gt=0)
    tts_timeout_s: float = Field(default=5, gt=0)
    embedding_timeout_s: float = Field(gt=0)

    @property
    def tts_voice_names(self) -> frozenset[str]:
        return _split(self.tts_voices)

    @property
    def stt_content_type_names(self) -> frozenset[str]:
        return _split(self.stt_content_types)


def _split(value: str) -> frozenset[str]:
    return frozenset(item.strip() for item in value.split(",") if item.strip())


def load_settings() -> Settings:
    try:
        return Settings()  # pyright: ignore[reportCallIssue]
    except ValidationError as exc:
        fields = ", ".join(str(error["loc"][0]).upper() for error in exc.errors())
        raise AppError(ErrorCode.CONFIG_INVALID, f"설정값이 없거나 잘못되었다: {fields}") from exc
