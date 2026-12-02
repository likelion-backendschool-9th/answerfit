package com.likelion.answerfit.auth.application.port.in;

/** docs/backend/user/local-login.md */
public interface LocalLoginUseCase {

    /** 이메일·비밀번호가 맞으면 액세스 토큰을 준다. 틀리면 LOGIN_FAILED, 정지 회원은 SUSPENDED */
    String login(String email, String password);
}
