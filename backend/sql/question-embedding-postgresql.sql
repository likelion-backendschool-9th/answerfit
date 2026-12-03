-- CS 모범답안 임베딩 저장(#142). 모범답안 임베딩 워커를 켜기 전에 적용한다. 워커가 승인 CS 질문을 모두 채운다.
CREATE TABLE IF NOT EXISTS question_embeddings (
    question_id bigint PRIMARY KEY REFERENCES questions (id) ON DELETE CASCADE,
    embedding_model varchar(100) NOT NULL,
    dimension integer NOT NULL,
    embedding real[] NOT NULL,
    content_hash varchar(64) NOT NULL,
    created_at timestamp with time zone NOT NULL
);
