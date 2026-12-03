-- AI 토큰 관리(#126)의 제공자별 월 예산. 운영 DB에 배포 전에 적용한다.
CREATE TABLE IF NOT EXISTS ai_token_budgets (
    provider varchar(20) PRIMARY KEY CHECK (provider IN ('anthropic', 'openai')),
    monthly_budget_usd numeric(12, 2) NOT NULL CHECK (monthly_budget_usd > 0),
    updated_at timestamptz NOT NULL
);

-- 관리자가 고른, 전체 기능에 쓸 LLM 제공자. 행은 id 1 하나뿐이다.
CREATE TABLE IF NOT EXISTS ai_active_provider (
    id smallint PRIMARY KEY CHECK (id = 1),
    provider varchar(20) NOT NULL CHECK (provider IN ('anthropic', 'openai')),
    updated_at timestamptz NOT NULL
);

-- AI 서버에서 가져온 제공자·작업별 사용량. hour_start는 UTC 정시다.
CREATE TABLE IF NOT EXISTS ai_usage_hourly (
    hour_start timestamptz NOT NULL,
    provider varchar(20) NOT NULL CHECK (provider IN ('anthropic', 'openai')),
    task varchar(40) NOT NULL,
    requests bigint NOT NULL,
    retried bigint NOT NULL,
    failed bigint NOT NULL,
    input_tokens bigint NOT NULL,
    output_tokens bigint NOT NULL,
    PRIMARY KEY (hour_start, provider, task)
);

-- 모델 선택의 요청 순서를 판별한다. 이미 적용한 설치에도 추가한다.
ALTER TABLE ai_active_provider ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0;

-- AI 인스턴스별 누적 사용량의 저장 완료 지점. 기록과 시간별 합계는 같은 트랜잭션에서 갱신한다.
CREATE TABLE IF NOT EXISTS ai_usage_checkpoints (
    id varchar(200) PRIMARY KEY,
    requests bigint NOT NULL,
    retried bigint NOT NULL,
    failed bigint NOT NULL,
    input_tokens bigint NOT NULL,
    output_tokens bigint NOT NULL
);
