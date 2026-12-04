package com.likelion.answerfit.user.application.port.in;

import java.time.Instant;
import java.util.List;

/**
 * 관리자 지정·해제. 지정과 해제는 관리자 행을 모두 잠그고 하나씩 한다. 기다리는 사이 요청한 관리자가 해제됐으면 FORBIDDEN이다.
 * 그래서 두 관리자가 서로를 동시에 해제해도 관리자가 0명이 되지 않는다. docs/backend/user/admin-roles.md
 */
public interface AdminAccountUseCase {

    /** 탈퇴하지 않은 관리자. 지정 기록이 없는 관리자가 먼저, 그다음 지정한 순서다 */
    List<AdminAccountView> admins();

    /**
     * 이메일(대소문자 무시)로 찾은 회원을 관리자로 올린다. 이메일이 비었으면 INVALID_INPUT, 없거나 탈퇴한 회원은 USER_NOT_FOUND,
     * 이미 관리자면 ALREADY_ADMIN, 이용 정지 중이면 ALREADY_SUSPENDED
     */
    void grant(Long adminId, String email);

    /** 일반 회원으로 내린다. 자기 자신은 CANNOT_REVOKE_SELF, 없거나 탈퇴한 회원은 USER_NOT_FOUND, 관리자가 아니면 NOT_ADMIN */
    void revoke(Long adminId, Long memberId);

    /** grantedAt·grantedBy(지정한 관리자의 닉네임)는 지정 기록이 없으면 null */
    record AdminAccountView(Long id, String nickname, String email, Instant grantedAt, String grantedBy) {
    }
}
