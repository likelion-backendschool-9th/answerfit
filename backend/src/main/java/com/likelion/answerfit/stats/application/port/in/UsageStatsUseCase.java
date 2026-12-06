package com.likelion.answerfit.stats.application.port.in;

import java.time.LocalDate;
import java.util.List;

/** 관리자 이용 통계. docs/backend/stats/README.md */
public interface UsageStatsUseCase {

    /** 오늘을 포함한 최근 days일(7·30·90)을 한국 날짜로 하루씩, 오래된 날부터 준다 */
    List<Day> usage(int days);

    /**
     * interviewsCompleted는 그날 시작한 면접 중 지금 완료된 수다. 완료율은 이 값을 interviewsStarted로 나눈다.
     * activeMembers는 그날 인증된 요청을 보낸 회원 수이고, 기록을 시작한 날 전에는 0이다
     */
    record Day(LocalDate date, long signups, long withdrawals, long activeMembers, long interviewsStarted,
            long interviewsCompleted) {
    }
}
