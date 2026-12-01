package com.likelion.answerfit.user.application.service;
import java.util.List;
import java.util.Optional;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.application.port.out.SocialAccountPort;
import com.likelion.answerfit.user.application.port.in.SocialSignupCommand;
import com.likelion.answerfit.user.domain.model.*;
import com.likelion.answerfit.global.exception.CustomException;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
class SocialLinkServiceTest {
    final UserPort users = mock(UserPort.class);
    final SocialAccountPort accounts = mock(SocialAccountPort.class);
    final SocialLinkService service = new SocialLinkService(users, accounts);
    User user(String password) { return User.restore(1L, "local@example.test", password, "회원", null, Role.USER, UserStatus.ACTIVE, null, null, null); }
    SocialSignupCommand verified() { return new SocialSignupCommand(SocialProvider.GITHUB, "provider-1", "verified@example.test", true, "계정"); }
    @Test void 검증된_제공자계정만_연결한다() {
        when(users.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(user("hash")));
        when(accounts.findByProviderAndProviderUserId(SocialProvider.GITHUB, "provider-1")).thenReturn(Optional.empty());
        when(accounts.findAllByUserId(1L)).thenReturn(List.of());
        service.link(1, verified());
        verify(accounts).save(argThat(a -> a.getUserId().equals(1L) && a.getProviderUserId().equals("provider-1")));
    }
    @Test void 다른회원에게_연결된_계정은_가져올수없다() {
        when(users.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(user("hash")));
        when(accounts.findByProviderAndProviderUserId(SocialProvider.GITHUB, "provider-1"))
            .thenReturn(Optional.of(SocialAccount.link(2L, SocialProvider.GITHUB, "provider-1", "other@example.test")));
        assertThatThrownBy(() -> service.link(1, verified())).isInstanceOf(CustomException.class);
        verify(accounts, never()).save(any());
    }
    @Test void 마지막_로그인수단은_해제하지못한다() {
        when(users.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(user(null)));
        when(accounts.findAllByUserId(1L)).thenReturn(List.of(SocialAccount.link(1L, SocialProvider.GITHUB, "provider-1", "a@example.test")));
        assertThatThrownBy(() -> service.unlink(1, SocialProvider.GITHUB)).isInstanceOf(CustomException.class);
        verify(accounts, never()).deleteByUserIdAndProvider(any(), any());
    }
    @Test void 비밀번호가_있으면_소셜연결을_해제할수있다() {
        when(users.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(user("hash")));
        when(accounts.findAllByUserId(1L)).thenReturn(List.of(SocialAccount.link(1L, SocialProvider.GITHUB, "provider-1", "a@example.test")));
        service.unlink(1, SocialProvider.GITHUB);
        verify(accounts).deleteByUserIdAndProvider(1L, SocialProvider.GITHUB);
    }
    @Test void 이메일_인증이_없으면_저장하지않는다() {
        when(users.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(user("hash")));
        assertThatThrownBy(() -> service.link(1, new SocialSignupCommand(SocialProvider.GITHUB, "id", "a@example.test", false, "계정")))
            .isInstanceOf(CustomException.class);
        verifyNoInteractions(accounts);
    }

    @Test void 동시에_다른회원이_연결한_계정은_서버오류로_숨기지않는다() {
        when(users.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(user("hash")));
        when(accounts.findByProviderAndProviderUserId(SocialProvider.GITHUB, "provider-1")).thenReturn(Optional.empty());
        when(accounts.findAllByUserId(1L)).thenReturn(List.of());
        when(accounts.save(any())).thenThrow(new com.likelion.answerfit.user.application.exception.DuplicateUserException(
            com.likelion.answerfit.global.exception.ErrorCode.SERVER_ERROR));
        assertThatThrownBy(() -> service.link(1, verified())).isInstanceOf(CustomException.class)
            .extracting("errorCode").isEqualTo(com.likelion.answerfit.global.exception.ErrorCode.FORBIDDEN);
    }
}
