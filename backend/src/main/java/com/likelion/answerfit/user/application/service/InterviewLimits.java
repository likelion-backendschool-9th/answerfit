package com.likelion.answerfit.user.application.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.user.application.port.out.UserPort.InterviewLimitSetting;

/**
 * 계정당 면접 횟수 한도의 기본값과 허용 범위. 기본값은 설정 answerfit.interview.limit(없으면 3)이다.
 * 기본값이 허용 범위(MIN..MAX)를 벗어나면 서버를 켜지 않는다
 */
@Component
class InterviewLimits {

    static final int MIN = 0;
    static final int MAX = 100;

    private final int defaultLimit;

    InterviewLimits(@Value("${answerfit.interview.limit:3}") int defaultLimit) {
        if (defaultLimit < MIN || defaultLimit > MAX) {
            throw new IllegalStateException("answerfit.interview.limit는 " + MIN + "~" + MAX + "이어야 합니다: " + defaultLimit);
        }
        this.defaultLimit = defaultLimit;
    }

    int defaultLimit() {
        return defaultLimit;
    }

    /** 무제한이면 null. 회원이 따로 정한 값이 없으면 기본값 */
    Integer effective(InterviewLimitSetting setting) {
        if (setting.unlimited()) return null;
        return setting.custom() == null ? defaultLimit : setting.custom();
    }
}
