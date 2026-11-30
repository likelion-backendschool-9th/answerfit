package com.likelion.answerfit.user.application.port.in;

import com.likelion.answerfit.user.domain.model.User;

/** 소셜 계정으로 회원을 찾거나 가입시킨다. auth의 소셜 로그인이 부른다 */
public interface SocialMemberUseCase {

    /**
     * 연결된 소셜 계정이면 그 회원을, 처음 온 계정이면 새 회원을 돌려준다.
     * 탈퇴 회원은 WITHDRAWN, 인증되지 않은 이메일은 EMAIL_NOT_VERIFIED, 같은 이메일의 회원이 있으면 EMAIL_ALREADY_REGISTERED.
     * 같은 계정·닉네임으로 동시에 가입하면 유일 조건 예외가 그대로 나간다. 부르는 쪽이 한 번 다시 부른다.
     */
    User findOrSignUp(SocialSignupCommand command);
}
