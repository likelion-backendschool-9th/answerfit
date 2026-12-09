-- 답변 평가 작업(#90). ANSWERFIT_EVALUATION_AI_ENABLED=true로 켜기 전에 적용한다.
-- interview_sessions.status에 CHECK 제약이 있으면 'ANALYSIS_FAILED'를 허용하도록 함께 바꾼다.
ALTER TABLE interview_questions
    ADD COLUMN IF NOT EXISTS answer_precheck varchar(20),
    ADD COLUMN IF NOT EXISTS rubric_meta text;

ALTER TABLE answer_evaluations
    ADD COLUMN IF NOT EXISTS rubric_version varchar(100),
    ADD COLUMN IF NOT EXISTS thread_result text,
    ADD COLUMN IF NOT EXISTS attempts smallint NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS available_at timestamp with time zone NOT NULL DEFAULT now(),
    ADD COLUMN IF NOT EXISTS lease_token varchar(36);

CREATE INDEX IF NOT EXISTS answer_evaluations_due_idx ON answer_evaluations (status, available_at);
