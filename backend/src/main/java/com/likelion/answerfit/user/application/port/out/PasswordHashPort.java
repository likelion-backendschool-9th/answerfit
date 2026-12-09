package com.likelion.answerfit.user.application.port.out;

/** 비밀번호를 해시로 바꾸고 맞는지 확인한다 */
public interface PasswordHashPort {

    /** UTF-8 72바이트를 넘으면 IllegalArgumentException */
    String hash(String rawPassword);

    /** UTF-8 72바이트를 넘으면 앞부분이 같아도 false */
    boolean matches(String rawPassword, String passwordHash);
}
