-- 운영 적용 전 담당자가 기존 DB의 제약과 migration 도구를 확인한다.
-- question-revisions-postgresql-draft.sql 적용 후, 새 애플리케이션 시작 전에 적용한다.
ALTER TABLE question_moderations ALTER COLUMN reason TYPE VARCHAR(600);

CREATE TABLE question_answer_jobs (
    id VARCHAR(36) PRIMARY KEY,
    question_id BIGINT NOT NULL REFERENCES questions(id),
    input_revision BIGINT NOT NULL,
    major VARCHAR(20) NOT NULL,
    category_id BIGINT,
    content TEXT NOT NULL,
    hint TEXT,
    status VARCHAR(20) NOT NULL,
    attempts INTEGER NOT NULL,
    available_at TIMESTAMPTZ NOT NULL,
    lease_token VARCHAR(36),
    CONSTRAINT uk_question_answer_jobs_input UNIQUE (question_id, input_revision)
);

CREATE INDEX idx_question_answer_jobs_ready ON question_answer_jobs (status, available_at);
