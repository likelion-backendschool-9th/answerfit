package com.likelion.answerfit.aitoken.application.port.out;

import java.math.BigDecimal;
import java.time.Instant;

/** 제공자 Admin API의 비용. 시간 구간은 UTC 기준이다 */
public interface ProviderUsagePort {

    /** anthropic 또는 openai */
    String provider();

    /** 관리자 키가 설정됐는지 */
    boolean connected();

    /** [start, end) 구간의 비용(USD). 읽지 못하면 UsageUnavailable */
    BigDecimal costUsd(Instant start, Instant end);

    final class UsageUnavailable extends RuntimeException {
        public UsageUnavailable() {
            super("제공자 사용량을 읽지 못했습니다.");
        }
    }
}
