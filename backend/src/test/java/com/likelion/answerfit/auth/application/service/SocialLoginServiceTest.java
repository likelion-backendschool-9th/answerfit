package com.likelion.answerfit.auth.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import com.likelion.answerfit.auth.application.port.in.SocialLoginCommand;
import com.likelion.answerfit.auth.application.port.out.AccessTokenPort;
import com.likelion.answerfit.auth.application.port.out.SocialUserInfoPort;
import com.likelion.answerfit.auth.domain.model.SocialUserInfo;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.exception.DuplicateUserException;
import com.likelion.answerfit.user.application.port.in.SocialMemberUseCase;
import com.likelion.answerfit.user.application.port.in.SocialSignupCommand;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.SocialProvider;
import com.likelion.answerfit.user.domain.model.User;
import com.likelion.answerfit.user.domain.model.UserStatus;

class SocialLoginServiceTest {

    private static final String KAKAO_REDIRECT = "http://localhost:3000/auth/kakao/callback";
    private static final User MEMBER = member(UserStatus.ACTIVE, null);

    private final SocialUserInfoPort kakao = mock(SocialUserInfoPort.class);
    private final SocialUserInfoPort github = mock(SocialUserInfoPort.class);
    private final SocialMemberUseCase socialMemberUseCase = mock(SocialMemberUseCase.class);
    private final AccessTokenPort accessTokenPort = mock(AccessTokenPort.class);
    private final SocialLoginService service = new SocialLoginService(List.of(kakao, github), socialMemberUseCase, accessTokenPort);

    private static User member(UserStatus status, String suspendedReason) {
        return User.restore(7L, "jiwoo@kakao.com", null, "지우", null, Role.USER, status, null, suspendedReason, null);
    }

    @BeforeEach
    void setUp() {
        when(kakao.provider()).thenReturn(SocialProvider.KAKAO);
        when(github.provider()).thenReturn(SocialProvider.GITHUB);
        when(kakao.fetchUserInfo("code", KAKAO_REDIRECT)).thenReturn(new SocialUserInfo("777", "jiwoo@kakao.com", true, "지우"));
        when(accessTokenPort.issue(7L, Role.USER)).thenReturn("token");
    }

    private String login() {
        return service.loginOrSignUp(new SocialLoginCommand(SocialProvider.KAKAO, "code", KAKAO_REDIRECT));
    }

    private static ErrorCode codeOf(Throwable e) {
        return ((CustomException) e).getErrorCode();
    }

    @Test
    void 제공자의_회원_정보로_회원을_찾거나_만들고_토큰을_준다() {
        when(socialMemberUseCase.findOrSignUp(any())).thenReturn(MEMBER);

        assertThat(login()).isEqualTo("token");

        verify(socialMemberUseCase).findOrSignUp(new SocialSignupCommand(SocialProvider.KAKAO, "777", "jiwoo@kakao.com", true, "지우"));
        verify(github, never()).fetchUserInfo(anyString(), anyString());
    }

    @Test
    void 요청한_제공자의_어댑터만_부른다() {
        String redirect = "http://localhost:3000/auth/github/callback";
        when(github.fetchUserInfo("code", redirect)).thenReturn(new SocialUserInfo("583231", "jiwoo@example.com", true, "jiwoo"));
        when(socialMemberUseCase.findOrSignUp(any())).thenReturn(MEMBER);

        service.loginOrSignUp(new SocialLoginCommand(SocialProvider.GITHUB, "code", redirect));

        verify(socialMemberUseCase).findOrSignUp(new SocialSignupCommand(SocialProvider.GITHUB, "583231", "jiwoo@example.com", true, "jiwoo"));
        verify(kakao, never()).fetchUserInfo(anyString(), anyString());
    }

    @Test
    void 어댑터가_없는_제공자는_SOCIAL_NOT_CONFIGURED() {
        assertThatThrownBy(() -> service.loginOrSignUp(new SocialLoginCommand(SocialProvider.GOOGLE, "code", "http://localhost:3000/auth/google/callback")))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.SOCIAL_NOT_CONFIGURED))
                .hasMessage("구글 로그인이 아직 설정되지 않았어요.");
    }

    @Test
    void 이용_정지된_회원은_사유와_함께_거절한다() {
        when(socialMemberUseCase.findOrSignUp(any())).thenReturn(member(UserStatus.SUSPENDED, "같은 질문을 반복해서 등록함"));

        assertThatThrownBy(this::login)
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.SUSPENDED))
                .hasMessage("이용이 정지된 계정이에요. 사유: 같은 질문을 반복해서 등록함");
        verify(accessTokenPort, never()).issue(any(), any());
    }

    @Test
    void 동시_가입으로_유일_조건에_걸리면_한_번_다시_해서_로그인한다() {
        when(socialMemberUseCase.findOrSignUp(any()))
                .thenThrow(new DataIntegrityViolationException("uk_user_social_accounts_provider_user"))
                .thenReturn(MEMBER);

        assertThat(login()).isEqualTo("token");

        verify(kakao, times(1)).fetchUserInfo(anyString(), anyString());
        verify(socialMemberUseCase, times(2)).findOrSignUp(any());
    }

    @Test
    void 닉네임이_동시에_쓰여도_한_번_다시_한다() {
        when(socialMemberUseCase.findOrSignUp(any()))
                .thenThrow(new DuplicateUserException(ErrorCode.DUPLICATE_NICKNAME))
                .thenReturn(MEMBER);

        assertThat(login()).isEqualTo("token");
    }

    @Test
    void 다시_해도_유일_조건에_걸리면_예외를_그대로_던진다() {
        when(socialMemberUseCase.findOrSignUp(any())).thenThrow(new DataIntegrityViolationException("uk"));

        assertThatThrownBy(this::login).isInstanceOf(DataIntegrityViolationException.class);
        verify(socialMemberUseCase, times(2)).findOrSignUp(any());
    }
}
