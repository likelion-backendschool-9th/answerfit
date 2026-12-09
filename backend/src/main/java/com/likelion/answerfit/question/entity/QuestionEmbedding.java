package com.likelion.answerfit.question.entity;

import java.time.Instant;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.util.Assert;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 문제은행 모범답안의 임베딩. CS 답변 유사도를 잴 때 AI 서버가 모범답안을 매번 다시 임베딩하지 않게 보낸다.
 * contentHash는 임베딩한 모범답안의 SHA-256이라, 모범답안이 바뀌면 맞지 않아 다시 만든다.
 */
@Entity
@Table(name = "question_embeddings")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class QuestionEmbedding {

    @Id
    @Column(name = "question_id")
    private Long questionId;

    @Column(name = "embedding_model", nullable = false, length = 100)
    private String embeddingModel;

    @Column(name = "dimension", nullable = false)
    private int dimension;

    // shortcut: 저장과 재사용만 해서 real[]로 둔다. 벡터 검색이 필요해지면 pgvector vector 열로 바꾼다.
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "embedding", nullable = false)
    private float[] embedding;

    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public QuestionEmbedding(Long questionId, String embeddingModel, float[] embedding, String contentHash) {
        Assert.notNull(questionId, "질문 ID는 필수입니다.");
        this.questionId = questionId;
        replace(embeddingModel, embedding, contentHash);
    }

    public void replace(String embeddingModel, float[] embedding, String contentHash) {
        Assert.hasText(embeddingModel, "임베딩 모델은 필수입니다.");
        Assert.isTrue(embedding != null && embedding.length > 0, "임베딩은 비어 있을 수 없습니다.");
        Assert.hasText(contentHash, "모범답안 해시는 필수입니다.");
        this.embeddingModel = embeddingModel;
        this.embedding = embedding.clone();
        this.dimension = embedding.length;
        this.contentHash = contentHash;
        this.createdAt = Instant.now();
    }

    public float[] getEmbedding() {
        return embedding.clone();
    }
}
