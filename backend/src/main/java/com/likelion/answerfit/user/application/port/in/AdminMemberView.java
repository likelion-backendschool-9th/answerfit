package com.likelion.answerfit.user.application.port.in;

import java.time.LocalDate;

import com.likelion.answerfit.user.domain.model.SocialProvider;

/**
 * 관리자 회원 목록의 한 줄. loginProvider가 null이면 이메일 로그인 회원이다.
 * lastSeenOn은 마지막 로그인 날이고, 로그인 기록이 없으면 가입일이다. suspension은 지금 정지 중일 때만 있다.
 * dailyLimit은 실제로 적용되는 하루 면접 한도이고, customDailyLimit이면 관리자가 따로 정한 값이다
 */
public record AdminMemberView(Long id, String nickname, String email, SocialProvider loginProvider, LocalDate joinedOn,
        LocalDate lastSeenOn, long interviews, long questions, Suspension suspension, int dailyLimit,
        boolean customDailyLimit) {

    /** releaseOn이 null이면 영구 정지다 */
    public record Suspension(LocalDate releaseOn, String reason) {
    }
}
