# AnswerFit AI 서버

Spring 백엔드만 호출하는 내부 서버다. LLM·임베딩·음성 API를 부르고 DB에는 연결하지 않는다.

## 준비

[uv](https://docs.astral.sh/uv/)가 필요하다. `ai-server/`에서 실행한다.

```bash
uv sync
cp .env.example .env   # 값을 채운다
```

작업별 모델은 `app/core/providers.py`에서 정한다. 쓰는 제공자의 키가 없으면 서버가 뜨지 않는다.

## 실행

```bash
uv run uvicorn --factory app.main:create_app --http h11
```

Spring의 Java HTTP 클라이언트가 보내는 HTTP/2 업그레이드 요청을 `h11`로 확인했으므로 `--http h11`을 유지한다.

`GET /internal/v1/health`를 뺀 모든 요청에 `X-Internal-Token` 헤더가 필요하다.

## API 더하기

`app/api/v1/`에 모듈을 하나 만들고 `router`와 `install(app, deps)`를 둔다. `install`은 그 API가 쓸 서비스를 만들어 `app.state`에 둔다. `main.py`와 `router.py`는 고치지 않는다. 여러 기능을 동시에 개발해도 두 파일에서 충돌이 나지 않게 하기 위해서다.

- 공용 의존성(설정, LLM runner, 평가 기준, HTTP·임베딩 클라이언트)은 `app/api/deps.py`의 `Deps`로 받는다.
- 설정은 `app/core/settings.py`에 기능별 주석 아래에 모아 둔다.

## 검사

```bash
uv run ruff check . && uv run ruff format --check . && uv run pyright && uv run pytest
```

테스트는 네트워크를 쓰지 않는다.

## 서류 분석 (#87)

`POST /internal/v1/document-analysis`는 Spring이 소유권을 확인한 원문을 받아 PDF/링크 본문과 JD 역량을 반환한다. 계약·제한·DB 상태는 [서류 분석](../docs/backend/document/analysis.md)에 있다. pypdf 7.2를 추가했고 `uv sync --locked`로 설치한다. 운영은 Linux 및 컨테이너 메모리 제한을 사용한다. macOS 개발 환경에서는 프로세스 메모리 rlimit를 적용하지 못한다.

## 판정 검증

사람이 판정한 정답지로 LLM 판정의 일치도를 잰다. CSV 형식은 `scripts/validate.py` 맨 위에 있다.

```bash
uv run python -m scripts.validate validation/정답지.csv         # 형식과 호출 수만 확인
uv run python -m scripts.validate validation/정답지.csv --run   # 실제 LLM 호출(비용 발생)
```

정답지에는 지원자 답변이 들어 있으므로 git에 올라가지 않는 `validation/` 폴더에 둔다.
