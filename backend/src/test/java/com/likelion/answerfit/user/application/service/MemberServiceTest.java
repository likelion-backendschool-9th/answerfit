package com.likelion.answerfit.user.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.MemberView;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.User;
import com.likelion.answerfit.user.domain.model.UserStatus;

class MemberServiceTest {

    private final UserPort userPort = mock(UserPort.class);
    private final MemberService memberService = new MemberService(userPort);

    @Test
    void 회원_정보를_돌려준다() {
        User user = User.restore(1L, "jiwoo@kakao.com", null, "지우", null, Role.USER, UserStatus.ACTIVE, null, null, null);
        when(userPort.findActiveById(1L)).thenReturn(Optional.of(user));

        assertThat(memberService.getMe(1L)).isEqualTo(MemberView.from(user));
        assertThat(memberService.getMe(1L).email()).isEqualTo("jiwoo@kakao.com");
        assertThat(memberService.findActiveMember(1L)).contains(MemberView.from(user));
    }

    @Test
    void 탈퇴했거나_없는_회원이면_401() {
        when(userPort.findActiveById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> memberService.getMe(1L))
                .isInstanceOfSatisfying(CustomException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
        assertThat(memberService.findActiveMember(1L)).isEmpty();
    }
}
