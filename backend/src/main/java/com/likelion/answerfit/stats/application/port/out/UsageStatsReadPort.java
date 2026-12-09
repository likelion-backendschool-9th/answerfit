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

    /** from 이후 하루라도 활성인 회원 수와 그중 이틀 이상 활성인 회원 수 */
    Visits visitsSince(LocalDate from);

    /** started 이후 면접을 시작했고 activeFrom 이후 활성 기록도 있는 회원 수 */
    long interviewersSince(Instant started, LocalDate activeFrom);

    /** from 이후 시작한 회차의 섹션을 면접 유형(EXPERIENCE·CS·PERSONALITY·PT)별로 센다. 한 회차에 유형이 여럿일 수 있다 */
    Map<String, Long> sectionTypesSince(Instant from);

    /** status·companyType은 표의 문자열 그대로다 */
    record Interview(Instant startedAt, String status, String companyType) {

        public boolean completed() {
            return "COMPLETED".equals(status);
        }
    }

    record Visits(long members, long returning) {
    }
}
