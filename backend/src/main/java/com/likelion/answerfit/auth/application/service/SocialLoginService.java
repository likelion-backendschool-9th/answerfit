package com.likelion.answerfit.auth.application.service;

import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import com.likelion.answerfit.auth.application.port.in.SocialLoginCommand;
import com.likelion.answerfit.auth.application.port.in.SocialLoginUseCase;
import com.likelion.answerfit.auth.application.port.out.AccessTokenPort;
import com.likelion.answerfit.auth.application.port.out.SocialUserInfoPort;
import com.likelion.answerfit.auth.domain.model.SocialUserInfo;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.exception.DuplicateUserException;
import com.likelion.answerfit.user.application.port.in.SocialMemberUseCase;
import com.likelion.answerfit.user.application.port.in.SocialSignupCommand;
import com.likelion.answerfit.user.domain.model.SocialProvider;
import com.likelion.answerfit.user.domain.model.User;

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
        User user;
        try {
            user = socialMemberUseCase.findOrSignUp(signup);
        } catch (DataIntegrityViolationException | DuplicateUserException e) {
            // 같은 소셜 계정이나 같은 닉네임으로 동시에 가입하면 유일 조건에 걸린다. 새 트랜잭션으로 한 번만 다시 한다.
            user = socialMemberUseCase.findOrSignUp(signup);
        }
        if (user.isSuspended()) {
            throw new CustomException(ErrorCode.SUSPENDED, suspendedMessage(user));
        }
        return accessTokenPort.issue(user.getId(), user.getRole());
    }

    /** 부를 때마다 고른다. 테스트가 어댑터 빈을 목으로 바꿔도 provider()를 나중에 정할 수 있다 */
    private SocialUserInfoPort portFor(SocialProvider provider) {
        return socialUserInfoPorts.stream()
                .filter(port -> port.provider() == provider)
                .findFirst()
                .orElseThrow(() -> new CustomException(ErrorCode.SOCIAL_NOT_CONFIGURED,
                        provider.getDisplayName() + " 로그인이 아직 설정되지 않았어요."));
    }

    private static String suspendedMessage(User user) {
        String reason = user.getSuspendedReason();
        String base = ErrorCode.SUSPENDED.getMessage();
        return reason == null || reason.isBlank() ? base : base + " 사유: " + reason;
    }
}
