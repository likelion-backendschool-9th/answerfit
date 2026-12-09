package com.likelion.answerfit.user.application.service;

import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntSupplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.SocialSignupCommand;
import com.likelion.answerfit.user.application.port.out.SocialAccountPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.KoreanDate;
import com.likelion.answerfit.user.domain.model.Nickname;
import com.likelion.answerfit.user.domain.model.SocialAccount;
import com.likelion.answerfit.user.domain.model.User;

/**
 * docs/backend/user/kakao-login.md, social-login.md
 * 소셜 계정으로 회원을 찾거나 가입시키는 한 번의 트랜잭션. 재시도는 SocialMemberService가 맡는다
 */
@Service
@Transactional
public class SocialMemberWriter {

    private static final int NICKNAME_TRIES = 20;

    private final UserPort userPort;
    private final SocialAccountPort socialAccountPort;
    private final IntSupplier nicknameNumber;

    @Autowired
    public SocialMemberWriter(UserPort userPort, SocialAccountPort socialAccountPort) {
        // "회원" 뒤 숫자 후보를 넉넉히 둬서 회원이 늘어도 겹칠 일이 드물게 한다
        this(userPort, socialAccountPort, () -> ThreadLocalRandom.current().nextInt(1000, 1_000_000));
    }

    SocialMemberWriter(UserPort userPort, SocialAccountPort socialAccountPort, IntSupplier nicknameNumber) {
        this.userPort = userPort;
        this.socialAccountPort = socialAccountPort;
        this.nicknameNumber = nicknameNumber;
    }

    /**
     * 같은 계정·닉네임으로 동시에 가입하면 DuplicateUserException. 찾거나 가입시킨 회원의 마지막 로그인 시각을 남긴다.
     * 정지된 회원은 로그인이 거절되므로 남기지 않는다
     */
    public User findOrSignUp(SocialSignupCommand command) {
        User user = socialAccountPort.findByProviderAndProviderUserId(command.provider(), command.providerUserId())
                .map(account -> userPort.findActiveById(account.getUserId())
                        .orElseThrow(() -> new CustomException(ErrorCode.WITHDRAWN)))
                .orElseGet(() -> signUp(command));
        if (!user.isSuspendedOn(KoreanDate.today())) {
            userPort.recordLogin(user.getId(), Instant.now());
        }
        return user;
    }

    /** 이메일이 인증됐고 같은 이메일의 회원이 없을 때만 가입시킨다. 기존 회원에 자동으로 연결하지 않는다 */
    private User signUp(SocialSignupCommand command) {
        if (command.email() == null || command.email().isBlank() || !command.emailVerified()) {
            throw new CustomException(ErrorCode.EMAIL_NOT_VERIFIED,
                    command.provider().getDisplayName() + " 계정의 이메일 인증을 마친 뒤 다시 시도해 주세요.");
        }
        if (userPort.existsByEmail(command.email())) {
            throw new CustomException(ErrorCode.EMAIL_ALREADY_REGISTERED);
        }
        User user = userPort.save(User.createSocial(command.email(), chooseNickname(command.nickname())));
        socialAccountPort.save(SocialAccount.link(user.getId(), command.provider(), command.providerUserId(), command.email()));
        return user;
    }

    /** 제공자의 닉네임이 규칙에 맞고 비어 있으면 쓰고, 아니면 "회원" 뒤에 숫자를 붙인다 */
    private String chooseNickname(String providerNickname) {
        if (Nickname.isValid(providerNickname) && !userPort.existsByNickname(providerNickname)) {
            return providerNickname;
        }
        for (int i = 0; i < NICKNAME_TRIES; i++) {
            String candidate = "회원" + nicknameNumber.getAsInt();
            if (!userPort.existsByNickname(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("비어 있는 닉네임을 만들지 못했습니다.");
    }
}
