package com.likelion.answerfit.user.application.port.in;
import com.likelion.answerfit.user.domain.model.SocialProvider;
public interface SocialLinkUseCase {
    void link(long memberId, SocialSignupCommand account);
    void unlink(long memberId, SocialProvider provider);
}
