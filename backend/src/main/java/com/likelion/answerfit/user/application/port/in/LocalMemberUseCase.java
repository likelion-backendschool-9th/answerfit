package com.likelion.answerfit.user.application.port.in;

/** 이메일·비밀번호로 회원을 확인한다. auth의 이메일 로그인이 부른다 */
public interface LocalMemberUseCase {

    /**
     * 이메일(앞뒤 공백·대소문자 무시)과 비밀번호가 맞는 회원을 돌려준다. 정지 여부는 부르는 쪽이 본다.
     * 없는 이메일, 틀린 비밀번호, 비밀번호가 없는 소셜 전용 회원, 탈퇴 회원은 모두 LOGIN_FAILED다
     */
    MemberView authenticate(String email, String password);
}
