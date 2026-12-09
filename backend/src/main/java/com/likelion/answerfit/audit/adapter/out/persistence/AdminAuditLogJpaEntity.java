package com.likelion.answerfit.audit.adapter.out.persistence;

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

/** 관리자 이력. 읽고 쓰기는 JdbcAdminAuditStore가 하고, 이 엔티티는 표 정의다. backend/sql/admin-audit-logs-postgresql.sql */
@Entity
@Table(name = "admin_audit_logs", indexes = @Index(name = "admin_audit_logs_occurred_at_idx", columnList = "occurred_at"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class AdminAuditLogJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    /** 조치한 관리자(users.id). 회원은 탈퇴해도 행이 남아 외래 키 없이 둔다 */
    @Column(name = "actor_id", nullable = false)
    private Long actorId;

    @Column(name = "action", nullable = false, length = 40)
    private String action;

    @Column(name = "target_id", length = 300)
    private String targetId;

    @Column(name = "target", length = 300)
    private String target;

    @Column(name = "reason", length = 300)
    private String reason;

    @Column(name = "detail", length = 300)
    private String detail;
}
