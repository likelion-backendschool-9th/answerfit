package com.likelion.answerfit.auth.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import com.likelion.answerfit.auth.application.port.out.AccessTokenPort;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.LocalMemberUseCase;
import com.likelion.answerfit.user.application.port.in.MemberView;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.UserStatus;

class LocalLoginServiceTest {

    private final LocalMemberUseCase localMemberUseCase = mock(LocalMemberUseCase.class);
    private final AccessTokenPort accessTokenPort = mock(AccessTokenPort.class);
    private final LocalLoginService service = new LocalLoginService(localMemberUseCase, accessTokenPort);

    private static MemberView member(UserStatus status, String reason) {
        return new MemberView(7L, "jiwoo@example.com", "지우", Role.USER, status, reason, null, null);
    }

    @Test
    void 확인된_회원에게_토큰을_준다() {
        when(localMemberUseCase.authenticate("jiwoo@example.com", "password1")).thenReturn(member(UserStatus.ACTIVE, null));
        when(accessTokenPort.issue(7L, Role.USER)).thenReturn("token");

        assertThat(service.login("jiwoo@example.com", "password1")).isEqualTo("token");
    }

    @Test
    void 이용_정지된_회원은_사유와_함께_거절한다() {
        when(localMemberUseCase.authenticate(any(), any())).thenReturn(member(UserStatus.SUSPENDED, "반복 등록"));

        assertThatThrownBy(() -> service.login("jiwoo@example.com", "password1"))
                .isInstanceOfSatisfying(CustomException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SUSPENDED))
                .hasMessage("이용이 정지된 계정이에요. 기간은 영구예요. 사유: 반복 등록");
        verify(accessTokenPort, never()).issue(any(), any());
    }
}
