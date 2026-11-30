-- 검토용 PostgreSQL 초안. 운영 DB·migration 도구·배포 순서 합의 전 실행하지 않는다.
-- 이전 버전 애플리케이션이 쓰는 동안은 버전을 갱신하지 않으므로 배포 시 쓰기 중단 또는 호환 전략이 필요하다.
ALTER TABLE questions ADD COLUMN revision BIGINT;
ALTER TABLE questions ADD COLUMN input_revision BIGINT;
UPDATE questions SET revision = COALESCE(revision, 0), input_revision = COALESCE(input_revision, 0)
WHERE revision IS NULL OR input_revision IS NULL;
ALTER TABLE questions ALTER COLUMN revision SET DEFAULT 0;
ALTER TABLE questions ALTER COLUMN revision SET NOT NULL;
ALTER TABLE questions ALTER COLUMN input_revision SET DEFAULT 0;
ALTER TABLE questions ALTER COLUMN input_revision SET NOT NULL;
