# Python 코드 스타일 · 작성 규칙 (AI 서버)

Spring 쪽 규칙 문서와 같은 원칙(재사용 우선, 범위 밖 수정 금지, 추측성 추상화 금지, 애매하면 질문)을 따른다. 이 문서는 Python에만 해당하는 규칙을 더한다.

## 0. 작업 원칙
- 작업 전에 지정 범위의 기존 코드와 `app/core`, `app/domain`을 먼저 읽고, 있는 함수·예외·스키마를 재사용한다. 같은 역할의 모듈을 새로 만들지 않는다.
- 지정 범위 밖 파일은 수정하지 않는다. 공통 모듈(`app/core`, `app/domain`, `app/prompts/blocks.py`) 수정이 필요하면 멈추고 질문한다.
- 요청하지 않은 기능, 미사용 코드, 추측성 추상화는 추가하지 않는다. 인터페이스(Protocol)는 구현체가 둘 이상 실제로 있을 때만 만든다. (예외: LLM 클라이언트는 OpenAI·Anthropic 두 구현이 있으므로 Protocol을 둔다.)
- 애매하면 한국어로 질문한 뒤 진행한다. 가정한 부분은 결과 보고에 적는다.
- 프론트엔드는 이미 구현되어 있다. 화면 변경이 꼭 필요하면 멈추고 묻는다(바꿀 화면, 이유, 화면을 바꾸지 않는 대안을 함께). 프론트 코드는 이 저장소에서 고치지 않는다.

## 1. 환경
- Python 3.12, 의존성 관리는 `uv` (`pyproject.toml` + `uv.lock`).
- 주요 라이브러리: FastAPI, Pydantic v2, pydantic-settings, httpx2, openai, anthropic, jinja2, pytest, pytest-asyncio. Groq STT는 SDK 없이 REST로, Edge TTS는 `edge-tts` 패키지로 부르고, HTTP 모킹은 `httpx2.MockTransport`를 쓴다.
- 린트·포맷: `ruff check`, `ruff format`. 타입 검사: `pyright`(basic). CI 없이도 커밋 전에 셋 다 통과시킨다.

## 2. 패키지 구조와 의존 방향
```
app/
├── main.py            # FastAPI 생성, 라우터 등록, 예외 핸들러, 시작 시 설정 검증
├── core/              # settings, providers(enum), errors, security, logging
├── api/v1/            # 라우터. 요청 검증 → 서비스 호출 → 응답 변환만
├── schemas/           # Pydantic 요청·응답 모델 (외부 계약)
├── services/          # 유형별 실행 흐름 (LLM 호출 순서, 검증, 재시도 조합)
├── domain/            # 순수 로직: 사전 검사, 근거 검증, 점수 계산, 꼬리질문 정책, 스키마 빌더
├── prompts/           # 프롬프트 템플릿과 Structured Outputs 스키마 생성
├── rubrics/           # 평가 기준 JSON 로딩·검증·레지스트리 + data/
└── clients/           # 외부 API 어댑터 (LLM, 임베딩, Groq STT, Edge TTS, 오디오 다운로드)
```
- 의존 방향: `api → services → (domain, prompts, rubrics, clients)`. `domain`은 표준 라이브러리만 쓴다(FastAPI·Pydantic·httpx2·SDK import 금지).
- `api`는 `services`만 호출한다. `services`는 FastAPI를 import하지 않는다.
- 외부 SDK(openai, anthropic, edge_tts)는 `clients/` 밖에서 import하지 않는다.
- 전역 가변 상태 금지. 평가 기준은 시작 시 한 번 읽어 불변 객체로 레지스트리에 둔다.

## 3. 코드 스타일
- 공개 함수·메서드에는 타입 힌트를 단다. `Any`는 LLM 원시 응답(dict)을 받는 경계에서만 쓴다.
- 요청·응답 모델은 `schemas/`의 Pydantic 모델로 작성한다. 외부 JSON 필드는 camelCase, Python 속성은 snake_case로 두고 `alias_generator=to_camel`, `populate_by_name=True`를 공통 베이스 모델에 설정한다. (Spring Jackson 기본값에 맞춘다. 99_open_issues 확인 항목)
- 도메인 값 객체는 `@dataclass(frozen=True)`로 쓴다.
- Enum은 `StrEnum`으로 쓰고, 값 문자열은 Spring·DB와 글자 그대로 같게 둔다 (`EXPERIENCE`, `PRIVATE` 등).
- 중첩 if 대신 early return. `None`을 반환해 실패를 숨기지 않는다. 실패는 예외로 알린다. "값 없음"이 정상인 경우만 `None`을 반환하고 docstring에 적는다.
- 임계값·가중치·글자 수 같은 숫자는 평가 기준 JSON이나 `core/settings.py`에서 읽는다. 코드에 직접 쓰지 않는다.
- 점수 비율 계산은 `fractions.Fraction`으로 한다(경계값 오차 방지). 최종 응답 직전에만 float로 바꾸고 소수 둘째 자리로 반올림한다.

## 4. API · 응답 · 예외
- 경로: `/internal/v1/{복수형-명사}`. 이 서버는 리소스를 만들지 않으므로 모든 POST는 200을 반환한다.
- 모든 요청에 `requestId`(Spring이 만든 UUID)를 받고 응답과 로그에 그대로 싣는다.
- 인증: 모든 라우터에 내부 토큰 검증 dependency(`X-Internal-Token`)를 건다. 헬스 체크만 예외.
- 비즈니스 예외는 `AppError(ErrorCode.XXX, message)` 하나로 던진다. `ErrorCode`는 `core/errors.py`의 enum 하나에 모은다(HTTP 상태 포함).
- 오류 응답 본문: `{"code": "...", "message": "...", "requestId": "..."}`.
- 라우터에서 try-except를 쓰지 않는다. 예외를 잡아서 무시하지 않는다. 외부 API 예외는 `clients/`에서 `AppError`로 바꿔 던진다.
- 맨 `except:`와 `except Exception: pass`는 금지한다.

## 5. 비동기 · 외부 호출
- 라우터와 서비스는 `async def`로 쓴다. 외부 호출은 비동기 클라이언트(`AsyncOpenAI`, `AsyncAnthropic`, `httpx2.AsyncClient`)로 한다.
- 외부 호출마다 타임아웃을 건다(값은 `ModelSpec`/settings). 재시도는 연결 오류·429·5xx·스키마 위반에만, 최대 1회. 타임아웃은 턴 경로(실시간)에서 재시도하지 않는다.
- 동시에 나가는 LLM 호출 수는 전역 세마포어(`LLM_MAX_CONCURRENCY`)로 제한하고, 턴이 아닌 호출은 그 절반까지만 쓴다.

## 6. 로그
- 남기는 것: requestId, sessionId, questionId, 엔드포인트, 모델, promptVersion, 입력·출력 토큰, 지연 시간, 오디오 길이, 오류 코드.
- 남기지 않는 것: 답변 원문, 서류 원문, 프롬프트 전문, LLM 응답 전문. 디버깅용 원문 로그는 `DEBUG_LOG_CONTENT=true`일 때 로컬에서만 허용한다.

## 7. 주석
- 필요한 곳에만 평서문(`~다`) 한 줄. 모듈·클래스·함수 설명은 docstring 한 줄, 코드 안은 `#`.
- 다는 곳: 모듈의 역할, 이름만으로 드러나지 않는 기능, 코드만으로 알 수 없는 평가 규칙과 그 근거(예: `# 가정형 답변은 mostly 상한 (common.json situational_cap)`).
- 쓰지 않는 것: 코드를 다시 말하는 주석, 문법 설명, 주석 처리한 코드.
- `# TODO: 사유`, 알고 남긴 한계는 `# shortcut: 한계, 고칠 시점`.

## 8. 테스트
- `tests/`는 `app/` 구조를 따른다. 단위 테스트는 네트워크를 쓰지 않는다. LLM·임베딩·음성은 가짜 클라이언트(`tests/fakes.py`)나 `httpx2.MockTransport`로 대체한다.
- `domain/`은 경계값 테스트를 반드시 둔다(점수 등급 경계, 하향 정책, 미측정 제외, 0점 규칙).
- 평가 기준 JSON은 실제 파일로 로딩 테스트를 한다(키 누락·가중치 합·ID 중복을 시작 시 잡는지).
- 실제 API를 부르는 스모크 테스트는 `@pytest.mark.live`로 표시하고 기본 실행에서 제외한다.

## 9. 결과 보고
- 추가·수정 파일, 작업 범위 밖 영향 여부, 가정한 내용, 남은 TODO를 보고한다.
