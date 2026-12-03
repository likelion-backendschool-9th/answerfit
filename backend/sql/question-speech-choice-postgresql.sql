-- 면접관 목소리·속도 선택(#134). 면접 생성 API가 voice·speed를 받기 전에 적용한다. 비어 있으면 남성·보통으로 읽는다.
ALTER TABLE interview_sessions ADD COLUMN IF NOT EXISTS speech_voice varchar(10);
ALTER TABLE interview_sessions ADD COLUMN IF NOT EXISTS speech_rate varchar(10);
