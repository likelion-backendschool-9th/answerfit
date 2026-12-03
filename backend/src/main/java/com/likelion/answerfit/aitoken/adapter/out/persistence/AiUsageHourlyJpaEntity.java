package com.likelion.answerfit.aitoken.adapter.out.persistence;

import java.io.Serializable;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** 제공자·작업별 시간 사용량. 읽고 쓰기는 JdbcUsageLedger가 하고, 이 엔티티는 표 정의다. backend/sql/ai-token-budget-postgresql.sql */
@Entity
@Table(name = "ai_usage_hourly")
@IdClass(AiUsageHourlyJpaEntity.Key.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class AiUsageHourlyJpaEntity {

    @Id
    @Column(name = "hour_start")
    private Instant hour;

    @Id
    @Column(name = "provider", length = 20)
    private String provider;

    @Id
    @Column(name = "task", length = 40)
    private String task;

    @Column(name = "requests", nullable = false)
    private long requests;

    @Column(name = "retried", nullable = false)
    private long retried;

    @Column(name = "failed", nullable = false)
    private long failed;

    @Column(name = "input_tokens", nullable = false)
    private long inputTokens;

    @Column(name = "output_tokens", nullable = false)
    private long outputTokens;

    record Key(Instant hour, String provider, String task) implements Serializable {
    }
}
