package com.likelion.answerfit.user.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.SocialSignupCommand;
import com.likelion.answerfit.user.application.port.out.SocialAccountPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.SocialAccount;
import com.likelion.answerfit.user.domain.model.SocialProvider;
import com.likelion.answerfit.user.domain.model.User;
import com.likelion.answerfit.user.domain.model.UserStatus;

class SocialMemberServiceTest {

    private final UserPort userPort = mock(UserPort.class);
    private final SocialAccountPort socialAccountPort = mock(SocialAccountPort.class);
    private final SocialMemberService service = new SocialMemberService(userPort, socialAccountPort, () -> 4821);

    @BeforeEach
    void setUp() {
        // 저장소가 ID를 붙여 돌려준다
        when(userPort.save(any())).thenAnswer(invocation -> withId(invocation.getArgument(0), 1L));
    }

    private static User withId(User user, long id) {
        return User.restore(id, user.getEmail(), user.getPasswordHash(), user.getNickname(), user.getProfileImageKey(),
                user.getRole(), user.getStatus(), user.getSuspendedAt(), user.getSuspendedReason(), user.getDeletedAt());
    }

    private static SocialSignupCommand kakao(String email, boolean verified, String nickname) {
        return new SocialSignupCommand(SocialProvider.KAKAO, "777", email, verified, nickname);
    }

    private static ErrorCode codeOf(Throwable e) {
        return ((CustomException) e).getErrorCode();
    }

    private void linkedTo(long userId) {
        when(socialAccountPort.findByProviderAndProviderUserId(SocialProvider.KAKAO, "777"))
                .thenReturn(Optional.of(SocialAccount.restore(10L, userId, SocialProvider.KAKAO, "777", "jiwoo@kakao.com")));
    }

    @Test
    void 처음_온_계정은_회원과_소셜_계정을_만든다() {
        User user = service.findOrSignUp(kakao("jiwoo@kakao.com", true, "지우"));

        assertThat(user.getId()).isEqualTo(1L);
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userPort).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("jiwoo@kakao.com");
        assertThat(saved.getValue().getNickname()).isEqualTo("지우");
        assertThat(saved.getValue().getPasswordHash()).isNull();
        ArgumentCaptor<SocialAccount> account = ArgumentCaptor.forClass(SocialAccount.class);
        verify(socialAccountPort).save(account.capture());
        assertThat(account.getValue().getUserId()).isEqualTo(1L);
        assertThat(account.getValue().getProvider()).isEqualTo(SocialProvider.KAKAO);
        assertThat(account.getValue().getProviderUserId()).isEqualTo("777");
    }

    @Test
    void 연결된_계정은_그_회원을_돌려준다() {
        User member = User.restore(1L, "jiwoo@kakao.com", null, "지우", null, Role.USER, UserStatus.ACTIVE, null, null, null);
        linkedTo(1L);
        when(userPort.findActiveById(1L)).thenReturn(Optional.of(member));

        assertThat(service.findOrSignUp(kakao("jiwoo@kakao.com", true, "지우"))).isSameAs(member);
        verify(userPort, never()).save(any());
    }

    @Test
    void 탈퇴한_회원의_계정은_거절한다() {
        linkedTo(1L);
        when(userPort.findActiveById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findOrSignUp(kakao("jiwoo@kakao.com", true, "지우")))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.WITHDRAWN));
    }

    @Test
    void 인증되지_않은_이메일이나_없는_이메일은_가입하지_않는다() {
        assertThatThrownBy(() -> service.findOrSignUp(kakao("jiwoo@kakao.com", false, "지우")))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.EMAIL_NOT_VERIFIED))
                .hasMessage("카카오 계정의 이메일 인증을 마친 뒤 다시 시도해 주세요.");
        assertThatThrownBy(() -> service.findOrSignUp(kakao(null, true, "지우")))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.EMAIL_NOT_VERIFIED));
        verify(userPort, never()).save(any());
    }

    @Test
    void 인증되지_않은_이메일_안내에_제공자_이름이_들어간다() {
        SocialSignupCommand github = new SocialSignupCommand(SocialProvider.GITHUB, "583231", "jiwoo@example.com", false, "jiwoo");

        assertThatThrownBy(() -> service.findOrSignUp(github))
                .hasMessage("GitHub 계정의 이메일 인증을 마친 뒤 다시 시도해 주세요.");
    }

    @Test
    void 같은_이메일의_회원이_있으면_연결하지_않고_거절한다() {
        when(userPort.existsByEmail("Jiwoo@kakao.com")).thenReturn(true);

        assertThatThrownBy(() -> service.findOrSignUp(kakao("Jiwoo@kakao.com", true, "지우")))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.EMAIL_ALREADY_REGISTERED));
        verify(socialAccountPort, never()).save(any());
    }

    @Test
    void 규칙에_맞지_않거나_쓰이는_닉네임은_회원과_숫자로_바꾼다() {
        when(userPort.existsByNickname("지우")).thenReturn(true);
        for (String nickname : new String[] {"지 우", "지", "열세글자가넘는아주긴닉네임", "지우", "jiwoo-kim", null}) {
            service.findOrSignUp(kakao("jiwoo@kakao.com", true, nickname));
        }
        ArgumentCaptor<User> users = ArgumentCaptor.forClass(User.class);
        verify(userPort, times(6)).save(users.capture());
        assertThat(users.getAllValues()).extracting(User::getNickname).containsOnly("회원4821");
    }

    @Test
    void 만든_닉네임이_계속_쓰이고_있으면_실패한다() {
        when(userPort.existsByNickname(anyString())).thenReturn(true);

        assertThatThrownBy(() -> service.findOrSignUp(kakao("jiwoo@kakao.com", true, null)))
                .isInstanceOf(IllegalStateException.class);
    }
}
