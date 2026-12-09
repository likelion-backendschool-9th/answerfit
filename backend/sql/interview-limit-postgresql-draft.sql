-- 계정당 면접 한도(#124) 검토용 PostgreSQL 초안. 운영 DB·migration 도구·배포 순서 합의 전 실행하지 않는다.
-- 하루 한도(#72) 초안 daily-limit-postgresql-draft.sql을 대신한다. 그 초안을 이미 적용했다면 아래 DROP이 열을 지운다.
-- 하루 기준 값은 계정당 기준과 뜻이 달라 옮기지 않는다. NULL이면 설정 answerfit.interview.limit(기본 3)을 쓴다.
ALTER TABLE users DROP COLUMN IF EXISTS daily_interview_limit;
ALTER TABLE users ADD COLUMN IF NOT EXISTS interview_limit INTEGER
    CONSTRAINT users_interview_limit_range CHECK (interview_limit BETWEEN 0 AND 100);
ALTER TABLE users ADD COLUMN IF NOT EXISTS interview_unlimited BOOLEAN NOT NULL DEFAULT FALSE;
