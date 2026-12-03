package com.likelion.answerfit.aitoken.application.port.out;

import java.util.List;

/** AI 서버가 아는 제공자별 모델, API 키 여부, 크레딧·한도 소진 장애. ai-server/docs/api-examples/llm-status/ok.json */
public interface LlmStatusPort {

    /**
     * 관리자가 고른 제공자를 함께 보내 AI 서버가 그 제공자를 쓰게 한다. 응답의 usageSource별 누적 사용량은 구현이 체크포인트와 비교해 저장한다.
     * AI 서버에 닿지 못하면 LlmStatusUnavailable
     */
    List<ProviderStatus> statuses();

    /**
     * provider는 openai·anthropic. models는 이 제공자를 고르면 쓰는 모델, keyConfigured는 AI 서버에 API 키가 있는지,
     * active는 지금 전체 기능에 쓰는 제공자인지다. outageId는 소진 장애가 이어지는 동안 같고, 장애가 없으면 null이다
     */
    record ProviderStatus(String provider, List<String> models, String outageId, boolean keyConfigured, boolean active) {
    }

    /**
     * 제공자·작업별 사용량. requests는 작업 요청 수, retried는 첫 시도가 실패해 다시 부른 요청 수, failed는 끝내 실패한 요청 수,
     * 토큰은 응답을 받은 모든 시도의 합이다
     */
    record TaskUsage(String provider, String task, long requests, long retried, long failed, long inputTokens,
            long outputTokens) {
    }

    final class LlmStatusUnavailable extends RuntimeException {
        public LlmStatusUnavailable() {
            super("AI 서버의 제공자 상태를 읽지 못했습니다.");
        }
    }
}
