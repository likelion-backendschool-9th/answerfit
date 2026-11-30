package com.likelion.answerfit.question.admin.domain;

import static com.likelion.answerfit.question.admin.domain.AdminAccessPolicy.Decision.*;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AdminAccessPolicyTest {
    @Test
    void 유효한_활성_관리자만_허용한다() {
        assertThat(AdminAccessPolicy.decide(1L, true, true, false, true, true)).isEqualTo(ALLOW);
        assertThat(AdminAccessPolicy.decide(1L, true, true, false, false, true)).isEqualTo(FORBIDDEN);
        assertThat(AdminAccessPolicy.decide(1L, true, true, false, true, false)).isEqualTo(FORBIDDEN);
    }

    @Test
    void 잘못된_인증정보와_탈퇴는_권한보다_먼저_거절한다() {
        assertThat(AdminAccessPolicy.decide(null, true, true, false, true, true)).isEqualTo(UNAUTHENTICATED);
        assertThat(AdminAccessPolicy.decide(0L, true, true, false, true, true)).isEqualTo(UNAUTHENTICATED);
        assertThat(AdminAccessPolicy.decide(-1L, true, true, false, true, true)).isEqualTo(UNAUTHENTICATED);
        assertThat(AdminAccessPolicy.decide(1L, false, true, false, false, true)).isEqualTo(UNAUTHENTICATED);
        assertThat(AdminAccessPolicy.decide(1L, true, false, false, true, false)).isEqualTo(UNAUTHENTICATED);
        assertThat(AdminAccessPolicy.decide(1L, true, true, true, false, false)).isEqualTo(UNAUTHENTICATED);
    }
}
