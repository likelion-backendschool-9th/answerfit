package com.likelion.answerfit.auth.application.port.in;

/** docs/backend/user/social-login.md */
public interface SocialLoginUseCase {

    /** 연결된 회원이면 로그인하고, 처음 온 소셜 계정이면 가입시킨다. 우리 서비스의 액세스 토큰을 돌려준다. */
    String loginOrSignUp(SocialLoginCommand command);
}
