package com.likelion.answerfit.user.application.service;

import java.time.Instant;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.DevAdminUseCase;
import com.likelion.answerfit.user.application.port.in.MemberView;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.User;

import lombok.RequiredArgsConstructor;

/** 운영 배포 전 삭제 (#69). docs/backend/user/dev-admin-login.md */
@ConditionalOnProperty(name = "answerfit.dev-admin.enabled", havingValue = "true")
@Service
@RequiredArgsConstructor
@Transactional
public class DevAdminService implements DevAdminUseCase {

    static final String EMAIL = "admin@answerfit.local";
    static final String NICKNAME = "관리자";

    private final UserPort userPort;

    @Override
    public MemberView findOrCreateDevAdmin() {
        User admin = userPort.findActiveByEmail(EMAIL).orElseGet(() -> userPort.save(User.createAdmin(EMAIL, nickname())));
        if (admin.getRole() != Role.ADMIN) {
            // 누군가 같은 이메일로 가입한 일반 회원을 관리자로 올리지 않는다
            throw new CustomException(ErrorCode.EMAIL_ALREADY_REGISTERED);
        }
        MemberView member = MemberView.from(admin);
        if (!member.isSuspended()) {
            userPort.recordLogin(member.id(), Instant.now());
        }
        return member;
    }

    /** "관리자"를 다른 회원이 쓰고 있으면 뒤에 숫자를 붙인다 */
    private String nickname() {
        if (!userPort.existsByNickname(NICKNAME)) {
            return NICKNAME;
        }
        for (int i = 2; i < 100; i++) {
            if (!userPort.existsByNickname(NICKNAME + i)) {
                return NICKNAME + i;
            }
        }
        throw new IllegalStateException("관리자 닉네임을 정하지 못했습니다.");
    }
}
