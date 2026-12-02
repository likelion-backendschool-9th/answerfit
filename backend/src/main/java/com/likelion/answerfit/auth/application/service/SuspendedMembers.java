package com.likelion.answerfit.auth.application.service;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.MemberView;

/** 이용 정지된 회원은 로그인 방식과 관계없이 사유와 함께 막는다 */
final class SuspendedMembers {

    private SuspendedMembers() {
    }

    static void reject(MemberView member) {
        if (!member.isSuspended()) {
            return;
        }
        String reason = member.suspendedReason();
        String base = ErrorCode.SUSPENDED.getMessage();
        throw new CustomException(ErrorCode.SUSPENDED, reason == null || reason.isBlank() ? base : base + " 사유: " + reason);
    }
}
