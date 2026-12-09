-- 공기업 PT 면접. 운영 DB에 배포 전에 적용한다. docs/backend/interview/pt.md
-- 후보 표(interview_pt_articles)에 NCS 발표과제를 함께 둔다. 과제는 링크·날짜가 없어 두 열의 NOT NULL을 푼다.
-- NULL을 허용하는 열 추가와 제약 완화라 기존 행과 이전 버전 애플리케이션에 영향이 없다.
ALTER TABLE interview_pt_articles ALTER COLUMN url DROP NOT NULL;
ALTER TABLE interview_pt_articles ALTER COLUMN published_at DROP NOT NULL;
ALTER TABLE interview_pt_articles ADD COLUMN IF NOT EXISTS task_id varchar(30);   -- 공기업 과제 ID(pt_tasks.json)
ALTER TABLE interview_pt_articles ADD COLUMN IF NOT EXISTS background text;       -- 공기업 과제 배경자료
ALTER TABLE interview_pt_articles ADD COLUMN IF NOT EXISTS artifact varchar(20);  -- 메모에 꼭 적을 산출물(none·code·diagram)
