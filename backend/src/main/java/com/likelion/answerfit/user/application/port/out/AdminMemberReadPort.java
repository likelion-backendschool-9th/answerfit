package com.likelion.answerfit.user.application.port.out;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.likelion.answerfit.user.domain.model.SocialProvider;
import com.likelion.answerfit.user.domain.model.UserStatus;

/** 관리자 회원 화면을 위한 읽기 전용 조회. 탈퇴 회원은 빠진다 */
public interface AdminMemberReadPort {

    /** 가입 순서 */
    List<MemberRow> findAllActive();

    long countJoinedSince(Instant from);

    long countLoggedInSince(Instant from);

    long countReleasedSince(Instant from);

    /** 탈퇴하지 않은 관리자. 지정 기록이 없는 관리자(SQL로 지정한 첫 관리자 등)가 먼저, 그다음 지정한 순서다 */
    List<AdminRow> findAdmins();

    /** grantedAt·grantedBy는 지정 기록이 없으면 null. grantedBy는 지정한 관리자의 지금 닉네임이다 */
    record AdminRow(Long id, String nickname, String email, Instant grantedAt, String grantedBy) {
    }

    /** firstProvider는 가장 먼저 연결한 소셜 계정, 없으면 null. interviewLimit은 따로 정하지 않았으면 null */
    record MemberRow(Long id, String nickname, String email, boolean hasPassword, SocialProvider firstProvider,
            Instant createdAt, Instant lastLoginAt, UserStatus status, String suspendedReason, LocalDate suspendedUntil,
            Integer interviewLimit, boolean interviewUnlimited) {
    }
}
