package com.likelion.answerfit.user.adapter.out.security;

import java.nio.charset.StandardCharsets;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.user.application.port.out.PasswordHashPort;

/**
 * BCrypt는 비밀번호의 앞 72바이트만 쓴다. Spring의 구현은 그 뒤를 잘라 비교해서,
 * 72바이트 비밀번호 뒤에 아무 글자나 붙여도 맞는다고 답한다. 그래서 72바이트를 넘으면 여기서 막는다
 */
@Component
public class BcryptPasswordHashAdapter implements PasswordHashPort {

    static final int MAX_BYTES = 72;

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @Override
    public String hash(String rawPassword) {
        if (tooLong(rawPassword)) {
            throw new IllegalArgumentException("비밀번호는 UTF-8 기준 72바이트 이하여야 합니다.");
        }
        return encoder.encode(rawPassword);
    }

    @Override
    public boolean matches(String rawPassword, String passwordHash) {
        return !tooLong(rawPassword) && encoder.matches(rawPassword, passwordHash);
    }

    private static boolean tooLong(String rawPassword) {
        return rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES;
    }
}
