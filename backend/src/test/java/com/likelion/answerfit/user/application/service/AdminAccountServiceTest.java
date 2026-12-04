package com.likelion.answerfit.user.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.likelion.answerfit.audit.application.port.in.RecordAdminAction;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.out.AdminMemberReadPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.User;
import com.likelion.answerfit.user.domain.model.UserStatus;

// 권한 확인 테스트 포함: 지우지 않는다 (docs/testing.md)
class AdminAccountServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-04T03:00:00Z");

    private final UserPort userPort = mock(UserPort.class);
    private final RecordAdminAction audit = mock(RecordAdminAction.class);
    private final AdminAccountService service = new AdminAccountService(userPort, mock(AdminMemberReadPort.class), audit,
            Clock.fixed(NOW, ZoneOffset.UTC));

    private static User member(long id) {
        return User.restore(id, "m" + id + "@example.com", null, "회원" + id, null, Role.USER, UserStatus.ACTIVE, null, null, null);
    }

    private static void assertCode(Runnable call, ErrorCode code) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(CustomException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test
    void 지정하면_지정한_관리자와_시각을_남긴다() {
        when(userPort.lockAdminIds()).thenReturn(Set.of(1L));
        when(userPort.findActiveByEmail("m2@example.com")).thenReturn(Optional.of(member(2)));

        service.grant(1L, "  m2@example.com ");

        verify(userPort).changeRole(2L, Role.ADMIN, 1L, NOW);
    }

    @Test
    void 잠금을_기다리는_사이_해제된_관리자는_지정도_해제도_못_한다() {
        // 관리자 1과 2가 서로를 동시에 해제할 때, 늦게 잠금을 얻은 쪽은 이미 관리자가 아니다
        when(userPort.lockAdminIds()).thenReturn(Set.of(1L));

        assertCode(() -> service.revoke(2L, 1L), ErrorCode.FORBIDDEN);
        assertCode(() -> service.grant(2L, "m3@example.com"), ErrorCode.FORBIDDEN);
        verify(userPort, never()).changeRole(any(), any(), any(), any());
    }

    @Test
    void 자기_자신은_잠그기_전에_거절한다() {
        assertCode(() -> service.revoke(1L, 1L), ErrorCode.CANNOT_REVOKE_SELF);
        verify(userPort, never()).lockAdminIds();
    }

    @Test
    void 해제하면_지정_기록을_지운다() {
        when(userPort.lockAdminIds()).thenReturn(Set.of(1L, 2L));
        when(userPort.findActiveById(2L)).thenReturn(Optional.of(member(2)));

        service.revoke(1L, 2L);

        verify(userPort).changeRole(2L, Role.USER, null, null);
    }
}
