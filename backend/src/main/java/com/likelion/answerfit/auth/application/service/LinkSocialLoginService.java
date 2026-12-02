package com.likelion.answerfit.auth.application.service;

import com.likelion.answerfit.auth.application.port.in.LinkSocialLoginUseCase;
import com.likelion.answerfit.auth.application.port.in.SocialLoginCommand;
import com.likelion.answerfit.auth.application.port.out.SocialUserInfoPort;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;
import com.likelion.answerfit.user.application.port.in.SocialLinkUseCase;
import com.likelion.answerfit.user.application.port.in.SocialSignupCommand;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class LinkSocialLoginService implements LinkSocialLoginUseCase {
    private final List<SocialUserInfoPort> providers;
    private final MemberUseCase members;
    private final SocialLinkUseCase links;

    public void link(long memberId, SocialLoginCommand command) {
        if (members.getMe(memberId).isSuspended()) throw new CustomException(ErrorCode.SUSPENDED);
        var provider =
                providers.stream()
                        .filter(p -> p.provider() == command.provider())
                        .findFirst()
                        .orElseThrow(() -> new CustomException(ErrorCode.SOCIAL_NOT_CONFIGURED));
        var user = provider.fetchUserInfo(command.authorizationCode(), command.redirectUri());
        links.link(
                memberId,
                new SocialSignupCommand(
                        command.provider(),
                        user.providerUserId(),
                        user.email(),
                        user.emailVerified(),
                        user.nickname()));
    }
}
