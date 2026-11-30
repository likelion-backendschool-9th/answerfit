package com.likelion.answerfit.question.admin.domain;

import static com.likelion.answerfit.question.admin.domain.AdminAccessPolicy.Decision.*;
import static com.likelion.answerfit.question.admin.domain.AdminAccessPolicy.Role.*;
import static com.likelion.answerfit.question.admin.domain.AdminAccessPolicy.Status.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class AdminAccessPolicyTest {
    @Test
    void 활성_관리자만_허용하고_나머지는_권한을_거부한다() {
        assertThat(AdminAccessPolicy.decide(new AdminAccessPolicy.Candidate(1L, ADMIN, ACTIVE, null))).isEqualTo(ALLOW);
        assertThat(AdminAccessPolicy.decide(new AdminAccessPolicy.Candidate(1L, USER, ACTIVE, null))).isEqualTo(FORBIDDEN);
        assertThat(AdminAccessPolicy.decide(new AdminAccessPolicy.Candidate(1L, ADMIN, SUSPENDED, null))).isEqualTo(FORBIDDEN);
    }

    @Test
    void 누락되거나_탈퇴한_인증정보를_권한보다_먼저_거부한다() {
        assertThat(AdminAccessPolicy.decide(null)).isEqualTo(UNAUTHENTICATED);
        for (Long id : new Long[] {null, 0L, -1L})
            assertThat(AdminAccessPolicy.decide(new AdminAccessPolicy.Candidate(id, ADMIN, ACTIVE, null))).isEqualTo(UNAUTHENTICATED);
        assertThat(AdminAccessPolicy.decide(new AdminAccessPolicy.Candidate(1L, null, ACTIVE, null))).isEqualTo(UNAUTHENTICATED);
        assertThat(AdminAccessPolicy.decide(new AdminAccessPolicy.Candidate(1L, ADMIN, null, null))).isEqualTo(UNAUTHENTICATED);
        assertThat(AdminAccessPolicy.decide(new AdminAccessPolicy.Candidate(1L, USER, SUSPENDED, Instant.now()))).isEqualTo(UNAUTHENTICATED);
    }
}
