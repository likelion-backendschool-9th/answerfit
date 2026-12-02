package com.likelion.answerfit.aitoken.application.port.out;

import java.util.List;

/** AI 서버가 아는 제공자별 사용 모델과 크레딧·한도 소진 장애. ai-server/docs/api-examples/llm-status/ok.json */
public interface LlmStatusPort {

    /** AI 서버에 닿지 못하면 LlmStatusUnavailable */
    List<ProviderStatus> statuses();

    /** provider는 openai·anthropic. outageId는 소진 장애가 이어지는 동안 같고, 장애가 없으면 null이다 */
    record ProviderStatus(String provider, List<String> models, String outageId) {
    }

    final class LlmStatusUnavailable extends RuntimeException {
        public LlmStatusUnavailable() {
            super("AI 서버의 제공자 상태를 읽지 못했습니다.");
        }
    }
}
