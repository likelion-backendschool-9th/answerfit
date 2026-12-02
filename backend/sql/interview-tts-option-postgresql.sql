-- 면접관 목소리·속도(#134). NULL이면 남성·보통이다.
ALTER TABLE interview_sessions ADD COLUMN IF NOT EXISTS tts_voice VARCHAR(10);
ALTER TABLE interview_sessions ADD COLUMN IF NOT EXISTS tts_speed VARCHAR(10);
