package com.likelion.answerfit.user.application.service;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.LocalMemberUseCase;
import com.likelion.answerfit.user.application.port.in.MemberView;
import com.likelion.answerfit.user.application.port.out.PasswordHashPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.User;

import lombok.RequiredArgsConstructor;

/** docs/backend/user/local-login.md */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LocalMemberService implements LocalMemberUseCase {

    private final UserPort userPort;
    private final PasswordHashPort passwordHashPort;

    /** 회원이 없어도 해시 비교를 한 번 해서, 응답 시간으로 가입 여부를 알 수 없게 한다 */
    private volatile String dummyHash;

    /** 맞으면 마지막 로그인 시각을 남긴다. 정지된 회원은 로그인이 거절되므로 남기지 않는다 */
    @Override
    @Transactional
    public MemberView authenticate(String email, String password) {
        Optional<User> found = userPort.findActiveByEmail(email.strip().toLowerCase(Locale.ROOT));
        String hash = found.map(User::getPasswordHash).orElse(null);
        boolean matches = passwordHashPort.matches(password, hash == null ? dummyHash() : hash);
        if (hash == null || !matches) {
            throw new CustomException(ErrorCode.LOGIN_FAILED);
        }
        MemberView member = MemberView.from(found.get());
        if (!member.isSuspended()) {
            userPort.recordLogin(member.id(), Instant.now());
        }
        return member;
    }

    private String dummyHash() {
        if (dummyHash == null) {
            dummyHash = passwordHashPort.hash("answerfit-login-timing");
        }
        return dummyHash;
    }
}
