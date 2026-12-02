-- 하루 면접 한도(#72) 검토용 PostgreSQL 초안. 운영 DB·migration 도구·배포 순서 합의 전 실행하지 않는다.
-- NULL이면 설정 answerfit.interview.daily-limit(기본 3)을 쓴다. 기존 행과 이전 버전 애플리케이션에 영향이 없다.
ALTER TABLE users ADD COLUMN daily_interview_limit INTEGER
    CONSTRAINT users_daily_interview_limit_range CHECK (daily_interview_limit BETWEEN 0 AND 20);
