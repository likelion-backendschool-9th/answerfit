package com.likelion.answerfit.stats.application.port.out;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public interface UsageStatsReadPort {

    /** from 이후에 가입한 시각. 탈퇴한 회원도 센다 */
    List<Instant> signupsSince(Instant from);

    List<Instant> withdrawalsSince(Instant from);

    /** 날짜별 활성 회원 수. 활성이 없던 날은 빠진다 */
    Map<LocalDate, Long> activeMembersSince(LocalDate from);

    /** 회원이 지운 회차도 센다 */
    List<Interview> interviewsSince(Instant from);

    record Interview(Instant startedAt, boolean completed) {
    }
}
