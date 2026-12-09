package com.likelion.answerfit.user.application.port.in;

/** 이메일로 가입한다. 가입 폼의 이메일·닉네임 확인도 여기서 한다 */
public interface SignupUseCase {

    boolean isEmailAvailable(String email);

    boolean isNicknameAvailable(String nickname);

    void register(SignupCommand command);
}
