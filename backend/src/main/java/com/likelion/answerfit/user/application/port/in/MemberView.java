package com.likelion.answerfit.user.application.port.in;

import java.time.Instant;
import java.time.LocalDate;

import com.likelion.answerfit.user.domain.model.KoreanDate;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.User;
import com.likelion.answerfit.user.domain.model.UserStatus;

/**
 * 다른 계층·도메인에 넘기는 회원의 읽기 전용 값. 도메인 모델 User는 user 밖으로 내보내지 않는다.
 * 탈퇴하지 않은 회원만 담으므로 deletedAt은 항상 null이다.
 * status는 오늘(한국 시간) 기준이다. 풀리는 날이 지난 정지는 ACTIVE이고, 그때 suspendedReason·suspendedUntil은 null이다
 */
public record MemberView(Long id, String email, String nickname, Role role, UserStatus status, String suspendedReason,
        Instant deletedAt, LocalDate suspendedUntil) {

    public static MemberView from(User user) {
        return from(user, KoreanDate.today());
    }

    public static MemberView from(User user, LocalDate today) {
        boolean suspended = user.isSuspendedOn(today);
        return new MemberView(user.getId(), user.getEmail(), user.getNickname(), user.getRole(), user.statusOn(today),
                suspended ? user.getSuspendedReason() : null, user.getDeletedAt(), suspended ? user.getSuspendedUntil() : null);
    }

    public boolean isSuspended() {
        return status == UserStatus.SUSPENDED;
    }
}
