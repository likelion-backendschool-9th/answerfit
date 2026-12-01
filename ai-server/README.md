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
uv run uvicorn --factory app.main:create_app
```

`GET /internal/v1/health`를 뺀 모든 요청에 `X-Internal-Token` 헤더가 필요하다.

## 검사

```bash
uv run ruff check . && uv run ruff format --check . && uv run pyright && uv run pytest
```

테스트는 네트워크를 쓰지 않는다.

## 서류 분석 (#87)

`POST /internal/v1/document-analysis`는 Spring이 소유권을 확인한 원문을 받아 PDF/링크 본문과 JD 역량을 반환한다. 계약·제한·DB 상태는 [서류 분석](../docs/backend/document/analysis.md)에 있다. pypdf 7.2를 추가했고 `uv sync --locked`로 설치한다. 운영은 Linux 및 컨테이너 메모리 제한을 사용한다. macOS 개발 환경에서는 프로세스 메모리 rlimit를 적용하지 못한다.
