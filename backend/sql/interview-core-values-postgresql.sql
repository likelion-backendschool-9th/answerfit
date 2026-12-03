-- 인성 면접에서 직접 입력한 회사 핵심가치(#143). 면접 회차에 저장한다.
ALTER TABLE interview_sessions ADD COLUMN IF NOT EXISTS core_values text[] NOT NULL DEFAULT '{}';
