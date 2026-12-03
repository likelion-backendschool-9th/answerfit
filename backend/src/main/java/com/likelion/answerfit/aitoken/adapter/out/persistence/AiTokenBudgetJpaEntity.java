package com.likelion.answerfit.aitoken.adapter.out.persistence;

import java.math.BigDecimal;
import java.time.Instant;

import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 제공자별 월 예산(USD). backend/sql/ai-token-budget-postgresql.sql */
@Entity
@Table(name = "ai_token_budgets")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class AiTokenBudgetJpaEntity {

    @Id
    @Column(name = "provider", length = 20)
    private String provider;

    @Column(name = "monthly_budget_usd", nullable = false, precision = 12, scale = 2)
    private BigDecimal monthlyBudgetUsd;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    AiTokenBudgetJpaEntity(String provider, BigDecimal monthlyBudgetUsd) {
        this.provider = provider;
        this.monthlyBudgetUsd = monthlyBudgetUsd;
    }

    void change(BigDecimal usd) {
        this.monthlyBudgetUsd = usd;
    }
}
