package com.likelion.answerfit.aitoken.application.port.out;

/** 관리자가 고른, 전체 기능에 쓸 LLM 제공자 */
public interface ActiveProviderPort {

    /** anthropic 또는 openai. 고른 적이 없으면 null이고 AI 서버의 LLM_PROVIDER를 쓴다 */
    String activeProvider();

    void save(String provider);

    default Selection selection() {
        return new Selection(activeProvider(), 0);
    }

    record Selection(String provider, long version) {}

}
