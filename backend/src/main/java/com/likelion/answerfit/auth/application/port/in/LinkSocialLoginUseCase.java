package com.likelion.answerfit.auth.application.port.in;
public interface LinkSocialLoginUseCase {
    void link(long memberId, SocialLoginCommand command);
}
