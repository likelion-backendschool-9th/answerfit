package com.likelion.answerfit.aitoken.application.port.in;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** 관리자 AI 토큰 관리 화면(#126). docs/backend/aitoken/token-usage.md */
public interface AiTokenUseCase {

    Overview overview(Range range);

    /** 월 예산(USD). null이면 지운다. 없는 제공자나 범위 밖이면 INVALID_INPUT */
    void changeBudget(String provider, BigDecimal monthlyBudgetUsd);

    /** DAY는 최근 24시간(1시간 간격), WEEK는 최근 7일(1일), MONTH는 최근 30일(3일 간격) */
    enum Range { DAY, WEEK, MONTH }

    record Overview(Range range, List<ProviderView> providers) {
    }

    /**
     * connected는 관리자 키가 있는지다. 키가 없거나 제공자 사용량을 읽지 못하면(usageUnavailable) spentUsd와 series가 비어 있다.
     * remainingUsd는 예산과 이번 달 비용이 모두 있을 때만 있고, 예산을 넘으면 음수다.
     */
    record ProviderView(String provider, String label, List<String> models, boolean quotaExhausted, boolean connected,
            BigDecimal budgetUsd, BigDecimal spentUsd, BigDecimal remainingUsd, boolean usageUnavailable,
            List<Point> series) {
    }

    record Point(Instant start, long inputTokens, long outputTokens) {
    }
}
