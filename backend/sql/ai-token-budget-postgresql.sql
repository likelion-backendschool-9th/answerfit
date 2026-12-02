-- AI 토큰 관리(#126)의 제공자별 월 예산. 운영 DB에 배포 전에 적용한다.
CREATE TABLE IF NOT EXISTS ai_token_budgets (
    provider varchar(20) PRIMARY KEY CHECK (provider IN ('anthropic', 'openai')),
    monthly_budget_usd numeric(12, 2) NOT NULL CHECK (monthly_budget_usd > 0),
    updated_at timestamptz NOT NULL
);
