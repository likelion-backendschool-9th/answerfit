package com.likelion.answerfit.user.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class DailyLimitsTest {

    @Test
    void 기본값은_0부터_20까지_받는다() {
        assertThat(new DailyLimits(0).defaultLimit()).isZero();
        assertThat(new DailyLimits(20).defaultLimit()).isEqualTo(20);
    }

    @Test
    void 기본값이_범위를_벗어나면_서버를_켜지_않는다() {
        assertThatThrownBy(() -> new DailyLimits(-1)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new DailyLimits(21)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 회원이_따로_정한_값이_없으면_기본값이다() {
        DailyLimits limits = new DailyLimits(3);

        assertThat(limits.effective(null)).isEqualTo(3);
        assertThat(limits.effective(0)).isZero();
    }
}
