package com.likelion.answerfit.aitoken.application.port.in;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 관리자 AI 토큰 관리 화면(#126). docs/backend/aitoken/token-usage.md */
public interface AiTokenUseCase {

    Overview overview(Range range);

    /** 월 예산(USD). null이면 지운다. 없는 제공자나 범위 밖이면 INVALID_INPUT. 바꾸면 관리자 이력에 남긴다 */
    void changeBudget(long adminId, String provider, BigDecimal monthlyBudgetUsd);

    /**
     * 전체 기능에 쓸 LLM 제공자를 바꾼다. 없는 제공자나 AI 서버에 API 키가 없는 제공자면 INVALID_INPUT,
     * AI 서버에 닿지 못해 키를 확인하지 못하면 AI_STATUS_UNAVAILABLE
     */
    void changeActiveProvider(long adminId, String provider);

    /** 사용량을 모으는 기간. 한 번에 한 제공자만 쓰므로 둘 다 잡히게 길게 본다 */
    enum Range {
        WEEK(7), MONTH(30), QUARTER(90);

        private final int days;

        Range(int days) {
            this.days = days;
        }

        public int days() {
            return days;
        }
    }

    record Overview(Range range, List<ProviderView> providers, Usage usage) {
    }

    /**
     * keyConfigured는 AI 서버에 그 제공자의 API 키가 있는지다(AI 서버에 닿지 못하면 false). active는 전체 기능에 쓰는 제공자인지다.
     * connected는 비용을 읽는 관리자 키가 있는지다. 키가 없거나 제공자 비용을 읽지 못하면(usageUnavailable) spentUsd가 비어 있다.
     * remainingUsd는 예산과 이번 달 비용이 모두 있을 때만 있고, 예산을 넘으면 음수다.
     */
    record ProviderView(String provider, String label, List<String> models, boolean quotaExhausted, boolean keyConfigured,
            boolean active, boolean connected, BigDecimal budgetUsd, BigDecimal spentUsd, BigDecimal remainingUsd,
            boolean usageUnavailable) {
    }

    /** 기간 안에 AI 서버가 처리한 요청. providers는 제공자별 합계, tasks는 작업별, days는 한국 날짜별 요청 수다 */
    record Usage(List<ProviderUsage> providers, List<TaskUsage> tasks, List<DayUsage> days) {
    }

    /** costUsd는 제공자가 집계한 기간 비용이다. 관리자 키가 없거나 읽지 못하면 null이다 */
    record ProviderUsage(String provider, long requests, long retried, long failed, long inputTokens, long outputTokens,
            BigDecimal costUsd) {
    }

    /** providers는 그 작업을 처리한 제공자만 있다 */
    record TaskUsage(String task, Map<String, TaskStat> providers) {
    }

    record TaskStat(long requests, long inputTokens, long outputTokens) {
    }

    /** requests는 그날 제공자별 요청 수다. 요청이 없던 제공자는 없다 */
    record DayUsage(LocalDate day, Map<String, Long> requests) {
    }
}
