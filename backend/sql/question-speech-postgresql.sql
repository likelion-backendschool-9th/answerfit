-- 질문 음성 저장(#48). 질문 음성 API를 쓰기 전에 적용한다.
CREATE TABLE IF NOT EXISTS question_speeches (
    speech_key varchar(64) PRIMARY KEY,
    voice varchar(50) NOT NULL,
    audio bytea NOT NULL,
    created_at timestamp with time zone NOT NULL
);
