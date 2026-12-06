-- 관리자 계정 지정·해제. 운영 DB에 배포 전에 적용한다. docs/backend/user/admin-roles.md
-- NULL을 허용하는 열 추가라 기존 행과 이전 버전 애플리케이션에 영향이 없다. 기존 관리자는 지정 기록 없이 남는다.
ALTER TABLE users ADD COLUMN IF NOT EXISTS admin_granted_at TIMESTAMPTZ; -- 관리자로 지정한 시각
ALTER TABLE users ADD COLUMN IF NOT EXISTS admin_granted_by BIGINT;      -- 지정한 관리자(users.id). 탈퇴해도 행이 남아 FK 없이 둔다
