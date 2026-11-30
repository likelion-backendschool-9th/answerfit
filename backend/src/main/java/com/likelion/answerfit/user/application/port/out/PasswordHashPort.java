package com.likelion.answerfit.user.application.port.out;

/** 비밀번호를 해시로 바꾸고 맞는지 확인한다 */
public interface PasswordHashPort {

    String hash(String rawPassword);

    boolean matches(String rawPassword, String passwordHash);
}
