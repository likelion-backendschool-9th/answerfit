package com.likelion.answerfit.user.application.port.in;

import java.time.LocalDate;
import java.util.List;

/** 관리자의 회원 관리. docs/backend/user/admin-members.md */
public interface AdminMemberUseCase {

    /** 탈퇴하지 않은 회원 전체. 가입 순서다 */
    List<AdminMemberView> members();

    MemberSummaryView summary();

    /**
     * 정지한다. releaseOn(그 날 00:00 한국 시간에 풀림)이 null이면 영구다.
     * 없거나 탈퇴한 회원은 USER_NOT_FOUND, 자기 자신은 CANNOT_SUSPEND_SELF, 이미 정지 중이면 ALREADY_SUSPENDED,
     * 풀리는 날이 오늘이거나 지났으면 INVALID_INPUT
     */
    void suspend(Long adminId, Long memberId, LocalDate releaseOn, String reason);

    /** 정지를 푼다. 정지 중이 아니면 NOT_SUSPENDED */
    void release(Long adminId, Long memberId);

    /**
     * 계정당 면접 한도를 정한다. unlimited면 무제한, 아니고 limit이 null이면 기본값으로 돌아간다.
     * 0~100이 아니면 INVALID_INPUT, 없는 회원은 USER_NOT_FOUND
     */
    void changeInterviewLimit(Long adminId, Long memberId, Integer limit, boolean unlimited);
}
