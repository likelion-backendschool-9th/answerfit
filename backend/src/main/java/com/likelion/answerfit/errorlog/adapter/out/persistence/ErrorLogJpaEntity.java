package com.likelion.answerfit.errorlog.adapter.out.persistence;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** 관리자 오류 로그. 읽고 쓰기는 JdbcErrorLogStore가 하고, 이 엔티티는 표 정의다. backend/sql/error-logs-postgresql.sql */
@Entity
@Table(name = "error_logs", indexes = @Index(name = "error_logs_occurred_at_idx", columnList = "occurred_at"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class ErrorLogJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "source", nullable = false, length = 10)
    private String source;

    @Column(name = "level", nullable = false, length = 5)
    private String level;

    @Column(name = "logger", nullable = false, length = 255)
    private String logger;

    @Column(name = "message", nullable = false, columnDefinition = "text")
    private String message;

    @Column(name = "exception", columnDefinition = "text")
    private String exception;

    @Column(name = "ai_boot_id", length = 64)
    private String aiBootId;

    @Column(name = "ai_seq")
    private Long aiSeq;
}
