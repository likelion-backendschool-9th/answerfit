package com.likelion.answerfit.user.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.adapter.out.security.BcryptPasswordHashAdapter;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.User;
import com.likelion.answerfit.user.domain.model.UserStatus;

class LocalMemberServiceTest {

    private final UserPort userPort = mock(UserPort.class);
    private final BcryptPasswordHashAdapter passwords = new BcryptPasswordHashAdapter();
    private final LocalMemberService service = new LocalMemberService(userPort, passwords);

    private User member(String passwordHash) {
        return User.restore(7L, "jiwoo@example.com", passwordHash, "지우", null, Role.USER, UserStatus.ACTIVE, null, null, null);
    }

    private void assertLoginFailed(String email, String password) {
        assertThatThrownBy(() -> service.authenticate(email, password))
                .isInstanceOfSatisfying(CustomException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.LOGIN_FAILED));
    }

    @Test
    void 이메일은_앞뒤_공백과_대소문자를_무시하고_비밀번호가_맞으면_회원을_준다() {
        when(userPort.findActiveByEmail("jiwoo@example.com")).thenReturn(Optional.of(member(passwords.hash("password1"))));

        var found = service.authenticate("  Jiwoo@Example.com ", "password1");

        assertThat(found.id()).isEqualTo(7L);
        assertThat(found.role()).isEqualTo(Role.USER);
    }

    @Test
    void 틀린_비밀번호_없는_이메일_소셜_전용_회원은_모두_LOGIN_FAILED() {
        when(userPort.findActiveByEmail("jiwoo@example.com")).thenReturn(Optional.of(member(passwords.hash("password1"))));
        when(userPort.findActiveByEmail("social@kakao.com")).thenReturn(Optional.of(member(null)));
        when(userPort.findActiveByEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertLoginFailed("jiwoo@example.com", "password2");
        assertLoginFailed("nobody@example.com", "password1");
        assertLoginFailed("social@kakao.com", "answerfit-login-timing");
    }
}
