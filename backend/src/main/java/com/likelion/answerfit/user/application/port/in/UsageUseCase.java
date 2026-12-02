package com.likelion.answerfit.user.application.port.in;

/** 회원의 하루 면접 이용 현황. 날짜는 한국 시간 00:00에 바뀐다. docs/backend/user/daily-limit.md */
public interface UsageUseCase {

    /** 탈퇴했거나 없는 회원이면 UNAUTHORIZED */
    UsageView getUsage(Long userId);

    /** remainingToday는 0 밑으로 내려가지 않는다 */
    record UsageView(int dailyLimit, long usedToday, long remainingToday) {
    }
}
