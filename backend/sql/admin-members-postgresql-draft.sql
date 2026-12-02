-- 관리자 회원 관리(#71) 검토용 PostgreSQL 초안. 운영 DB·migration 도구·배포 순서 합의 전 실행하지 않는다.
-- 모두 NULL을 허용하는 열 추가라 기존 행과 이전 버전 애플리케이션에 영향이 없다.
ALTER TABLE users ADD COLUMN suspended_until DATE;              -- 정지가 풀리는 날(한국 시간 00:00). NULL이면 영구
ALTER TABLE users ADD COLUMN suspension_released_at TIMESTAMPTZ; -- 관리자가 마지막으로 정지를 푼 시각
ALTER TABLE users ADD COLUMN last_login_at TIMESTAMPTZ;          -- 마지막 로그인 시각
