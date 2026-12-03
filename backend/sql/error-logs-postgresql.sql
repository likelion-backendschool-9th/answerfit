-- 관리자 오류 로그. Spring과 AI 서버의 경고·오류를 14일 동안 보관한다(Spring이 매시간 지운다).
-- 예외는 종류와 호출 위치만 남기고 메시지는 남기지 않는다(원문이 섞일 수 있다).
-- ai_boot_id·ai_seq는 AI 서버 로그를 어디까지 읽었는지 기억한다. Spring 로그는 NULL이다.
CREATE TABLE IF NOT EXISTS error_logs (
    id bigserial PRIMARY KEY,
    occurred_at timestamp with time zone NOT NULL,
    source varchar(10) NOT NULL CHECK (source IN ('BACKEND', 'AI')),
    level varchar(5) NOT NULL CHECK (level IN ('WARN', 'ERROR')),
    logger varchar(255) NOT NULL,
    message text NOT NULL,
    exception text,
    ai_boot_id varchar(64),
    ai_seq bigint
);
CREATE INDEX IF NOT EXISTS error_logs_occurred_at_idx ON error_logs (occurred_at);
