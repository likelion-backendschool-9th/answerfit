package com.likelion.answerfit.user.application.port.out;

import java.time.LocalDate;

/** 회원이 활동한 날짜(user_daily_activities). docs/backend/stats/README.md */
public interface DailyActivityPort {

    /** 이미 있으면 아무것도 하지 않는다 */
    void insertIfAbsent(long userId, LocalDate day);

    /** day보다 앞선 날짜의 기록을 지운다 */
    int deleteBefore(LocalDate day);
}
