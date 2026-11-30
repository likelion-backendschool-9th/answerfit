package com.likelion.answerfit.user.application.port.out;

/** 비밀번호를 해시로 바꾼다 */
public interface PasswordHashPort {

    String hash(String rawPassword);
}
