package com.likelion.answerfit.auth.application.service;

import java.time.LocalDate;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.MemberView;

/** 이용 정지된 회원은 로그인 방식과 관계없이 사유·해제일과 함께 막는다. 로그인 뒤 API를 막을 때도 같은 문장을 쓴다 */
public final class SuspendedMembers {

    private SuspendedMembers() {
    }

    static void reject(MemberView member) {
        if (member.isSuspended()) {
            throw new CustomException(ErrorCode.SUSPENDED, message(member));
        }
    }

    /** 예: "이용이 정지된 계정이에요. 2026년 12월 8일 00:00에 풀려요. 사유: 광고 반복 등록" */
    public static String message(MemberView member) {
        LocalDate until = member.suspendedUntil();
        String period = until == null ? "기간은 영구예요."
                : until.getYear() + "년 " + until.getMonthValue() + "월 " + until.getDayOfMonth() + "일 00:00에 풀려요.";
        String reason = member.suspendedReason();
        String text = ErrorCode.SUSPENDED.getMessage() + " " + period;
        return reason == null || reason.isBlank() ? text : text + " 사유: " + reason;
    }
}
