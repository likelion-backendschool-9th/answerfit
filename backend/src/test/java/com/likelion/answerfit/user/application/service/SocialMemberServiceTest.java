package com.likelion.answerfit.user.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.exception.DuplicateUserException;
import com.likelion.answerfit.user.application.port.in.MemberView;
import com.likelion.answerfit.user.application.port.in.SocialSignupCommand;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.SocialProvider;
import com.likelion.answerfit.user.domain.model.User;
import com.likelion.answerfit.user.domain.model.UserStatus;

class SocialMemberServiceTest {

    private static final SocialSignupCommand KAKAO = new SocialSignupCommand(SocialProvider.KAKAO, "777", "jiwoo@kakao.com", true, "지우");
    private static final User MEMBER = User.restore(7L, "jiwoo@kakao.com", null, "지우", null, Role.USER, UserStatus.ACTIVE, null, null, null);

    private final SocialMemberWriter writer = mock(SocialMemberWriter.class);
    private final SocialMemberService service = new SocialMemberService(writer);

    @Test
    void 찾거나_가입한_회원을_읽기_전용_값으로_돌려준다() {
        when(writer.findOrSignUp(KAKAO)).thenReturn(MEMBER);

        MemberView member = service.findOrSignUp(KAKAO);

        assertThat(member.id()).isEqualTo(7L);
        assertThat(member.role()).isEqualTo(Role.USER);
        assertThat(member.isSuspended()).isFalse();
    }

    @Test
    void 동시_가입으로_유일_조건에_걸리면_새_트랜잭션으로_한_번_다시_한다() {
        when(writer.findOrSignUp(KAKAO))
                .thenThrow(new DuplicateUserException(ErrorCode.SERVER_ERROR))
                .thenReturn(MEMBER);

        assertThat(service.findOrSignUp(KAKAO).id()).isEqualTo(7L);
        verify(writer, times(2)).findOrSignUp(KAKAO);
    }

    @Test
    void 다시_해도_걸리면_예외를_그대로_던진다() {
        when(writer.findOrSignUp(KAKAO)).thenThrow(new DuplicateUserException(ErrorCode.DUPLICATE_NICKNAME));

        assertThatThrownBy(() -> service.findOrSignUp(KAKAO)).isInstanceOf(DuplicateUserException.class);
        verify(writer, times(2)).findOrSignUp(KAKAO);
    }
}
