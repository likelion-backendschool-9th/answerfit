package com.likelion.answerfit.auth.application.service;

import java.util.List;

import org.springframework.stereotype.Service;

import com.likelion.answerfit.auth.application.port.in.SocialLoginCommand;
import com.likelion.answerfit.auth.application.port.in.SocialLoginUseCase;
import com.likelion.answerfit.auth.application.port.out.AccessTokenPort;
import com.likelion.answerfit.auth.application.port.out.SocialUserInfoPort;
import com.likelion.answerfit.auth.domain.model.SocialUserInfo;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.MemberView;
import com.likelion.answerfit.user.application.port.in.SocialMemberUseCase;
import com.likelion.answerfit.user.application.port.in.SocialSignupCommand;
import com.likelion.answerfit.user.domain.model.SocialProvider;

import lombok.RequiredArgsConstructor;

/**
 * docs/backend/user/social-login.md
 * 트랜잭션을 걸지 않는다. 제공자 호출은 DB 커넥션을 잡지 않도록 밖에서 하고, 회원 찾기·가입은 user의 트랜잭션 안에서 한다.
 */
@Service
@RequiredArgsConstructor
public class SocialLoginService implements SocialLoginUseCase {

    private final List<SocialUserInfoPort> socialUserInfoPorts;
    private final SocialMemberUseCase socialMemberUseCase;
    private final AccessTokenPort accessTokenPort;

    @Override
    public String loginOrSignUp(SocialLoginCommand command) {
        SocialUserInfo userInfo = portFor(command.provider()).fetchUserInfo(command.authorizationCode(), command.redirectUri());
        SocialSignupCommand signup = new SocialSignupCommand(command.provider(), userInfo.providerUserId(),
                userInfo.email(), userInfo.emailVerified(), userInfo.nickname());
        MemberView member = socialMemberUseCase.findOrSignUp(signup);
        if (member.isSuspended()) {
            throw new CustomException(ErrorCode.SUSPENDED, suspendedMessage(member));
        }
        return accessTokenPort.issue(member.id(), member.role());
    }

    /** 부를 때마다 고른다. 테스트가 어댑터 빈을 목으로 바꿔도 provider()를 나중에 정할 수 있다 */
    private SocialUserInfoPort portFor(SocialProvider provider) {
        return socialUserInfoPorts.stream()
                .filter(port -> port.provider() == provider)
                .findFirst()
                .orElseThrow(() -> new CustomException(ErrorCode.SOCIAL_NOT_CONFIGURED,
                        provider.getDisplayName() + " 로그인이 아직 설정되지 않았어요."));
    }

    private static String suspendedMessage(MemberView member) {
        String reason = member.suspendedReason();
        String base = ErrorCode.SUSPENDED.getMessage();
        return reason == null || reason.isBlank() ? base : base + " 사유: " + reason;
    }
}
