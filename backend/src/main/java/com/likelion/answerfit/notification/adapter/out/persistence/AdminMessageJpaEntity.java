package com.likelion.answerfit.notification.adapter.out.persistence;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** 관리자가 보낸 메시지. 읽고 쓰기는 JdbcAdminMessageStore가 하고, 이 엔티티는 표 정의다. backend/sql/admin-messages-postgresql.sql */
@Entity
@Table(name = "admin_messages")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class AdminMessageJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sender_id", nullable = false)
    private Long senderId;

    /** 받는 관리자. null이면 회원 전체다 */
    @Column(name = "recipient_id")
    private Long recipientId;

    @Column(name = "content", nullable = false, length = 200)
    private String content;

    @Column(name = "sent_at", nullable = false)
    private Instant sentAt;
}
