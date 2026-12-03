-- 경험 면접 메인 질문의 경험 적합도(#140). 점수에는 넣지 않는다.
-- 경험을 지우면 사용·추천 경험 ID를 비운다. 사용 경험을 답변에서 확인하지 못하면 used_experience_id와 fit_level이 NULL이다.
CREATE TABLE IF NOT EXISTS answer_experience_fits (
    question_id bigint PRIMARY KEY REFERENCES interview_questions(id) ON DELETE CASCADE,
    used_experience_id bigint REFERENCES experiences(id) ON DELETE SET NULL,
    fit_level varchar(10) CHECK (fit_level IN ('GOOD', 'FAIR', 'POOR')),
    recommended_experience_id bigint REFERENCES experiences(id) ON DELETE SET NULL,
    fit_comment text,
    mismatch_comment text,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    -- 둘 중 하나가 NULL이면 통과한다
    CONSTRAINT answer_experience_fits_recommended_differs CHECK (recommended_experience_id <> used_experience_id)
);
