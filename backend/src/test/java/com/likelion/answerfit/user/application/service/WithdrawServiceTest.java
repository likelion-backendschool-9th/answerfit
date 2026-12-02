package com.likelion.answerfit.user.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.out.ProfileImagePort;
import com.likelion.answerfit.user.application.port.out.SocialAccountPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.User;
import com.likelion.answerfit.user.domain.model.UserStatus;

class WithdrawServiceTest {

    private final UserPort userPort = mock(UserPort.class);
    private final SocialAccountPort socialAccountPort = mock(SocialAccountPort.class);
    private final ProfileImagePort profileImagePort = mock(ProfileImagePort.class);
    private final WithdrawService withdrawService = new WithdrawService(userPort, socialAccountPort, profileImagePort);

    private static User member(String profileImageKey) {
        return User.restore(7L, "jiwoo@kakao.com", null, "지우", profileImageKey, Role.USER, UserStatus.ACTIVE, null, null, null);
    }

    @Test
    void 탈퇴한_회원을_저장하고_소셜_연결과_프로필_사진을_지운다() {
        when(userPort.findActiveByIdForUpdate(7L)).thenReturn(Optional.of(member("photo-key")));

        withdrawService.withdraw(7L);

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userPort).save(saved.capture());
        assertThat(saved.getValue().isWithdrawn()).isTrue();
        assertThat(saved.getValue().getEmail()).isEqualTo("withdrawn-7@deleted.invalid");
        verify(socialAccountPort).deleteAllByUserId(7L);
        verify(profileImagePort).delete("photo-key");
    }

    @Test
    void 기본_사진이면_사진은_지우지_않는다() {
        when(userPort.findActiveByIdForUpdate(7L)).thenReturn(Optional.of(member(null)));

        withdrawService.withdraw(7L);

        verify(profileImagePort, never()).delete(anyString());
    }

    @Test
    void 이미_탈퇴했거나_없는_회원이면_401() {
        when(userPort.findActiveByIdForUpdate(7L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> withdrawService.withdraw(7L))
                .isInstanceOfSatisfying(CustomException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
        verify(userPort, never()).save(any());
        verify(socialAccountPort, never()).deleteAllByUserId(any());
    }
}
