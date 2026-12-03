package com.likelion.answerfit.aitoken.adapter.out.persistence;

import java.time.Instant;

import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 전체 기능에 쓸 LLM 제공자. 행은 id 1 하나뿐이다. backend/sql/ai-token-budget-postgresql.sql */
@Entity
@Table(name = "ai_active_provider")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class AiActiveProviderJpaEntity {

    static final short ID = 1;

    @Id
    @Column(name = "id")
    private Short id;

    @Column(name = "provider", nullable = false, length = 20)
    private String provider;

    @Version
    @Column(nullable = false)
    private long version;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    AiActiveProviderJpaEntity(String provider) {
        this.id = ID;
        this.provider = provider;
    }

    void change(String provider) {
        this.provider = provider;
    }
}
