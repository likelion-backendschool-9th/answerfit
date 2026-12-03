package com.likelion.answerfit.aitoken.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 누적 스냅샷 재전송·역순 도착 시 이미 반영한 양을 다시 더하지 않게 한다. */
@Entity
@Table(name = "ai_usage_checkpoints")
class AiUsageCheckpointJpaEntity {
    @Id
    @Column(length = 200)
    private String id;
    @Column(nullable = false)
    private long requests;
    @Column(nullable = false)
    private long retried;
    @Column(nullable = false)
    private long failed;
    @Column(name = "input_tokens", nullable = false)
    private long inputTokens;
    @Column(name = "output_tokens", nullable = false)
    private long outputTokens;
}
