package com.likelion.answerfit.user.application.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 하루 면접 한도의 기본값과 허용 범위. 기본값은 설정 answerfit.interview.daily-limit(없으면 3)이다 */
@Component
class DailyLimits {

    static final int MIN = 0;
    static final int MAX = 20;

    private final int defaultLimit;

    DailyLimits(@Value("${answerfit.interview.daily-limit:3}") int defaultLimit) {
        this.defaultLimit = defaultLimit;
    }

    int defaultLimit() {
        return defaultLimit;
    }

    /** 회원이 따로 정한 값이 없으면 기본값 */
    int effective(Integer custom) {
        return custom == null ? defaultLimit : custom;
    }
}
