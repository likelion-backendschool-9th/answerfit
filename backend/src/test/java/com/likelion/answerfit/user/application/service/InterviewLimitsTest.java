package com.likelion.answerfit.user.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.likelion.answerfit.user.application.port.out.UserPort.InterviewLimitSetting;

class InterviewLimitsTest {

    @Test
    void 기본값은_0부터_100까지_받는다() {
        assertThat(new InterviewLimits(0).defaultLimit()).isZero();
        assertThat(new InterviewLimits(100).defaultLimit()).isEqualTo(100);
    }

    @Test
    void 기본값이_범위를_벗어나면_서버를_켜지_않는다() {
        assertThatThrownBy(() -> new InterviewLimits(-1)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new InterviewLimits(101)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 따로_정한_값이_없으면_기본값이고_무제한이면_null이다() {
        InterviewLimits limits = new InterviewLimits(3);

        assertThat(limits.effective(new InterviewLimitSetting(null, false))).isEqualTo(3);
        assertThat(limits.effective(new InterviewLimitSetting(0, false))).isZero();
        assertThat(limits.effective(new InterviewLimitSetting(5, true))).isNull();
    }
}
