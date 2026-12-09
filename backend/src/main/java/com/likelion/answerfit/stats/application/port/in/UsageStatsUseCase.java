package com.likelion.answerfit.stats.application.port.in;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 관리자 이용 통계. docs/backend/stats/README.md */
public interface UsageStatsUseCase {

    /** 오늘을 포함한 최근 days일(7·30·90)을 한국 날짜로 하루씩, 오래된 날부터 준다 */
    List<Day> usage(int days);

    /** 오늘을 포함한 최근 days일(7·30·90)을 한 묶음으로 본 분석 */
    Summary summary(int days);

    /**
     * interviewsCompleted는 그날 시작한 면접 중 지금 완료된 수다. 완료율은 이 값을 interviewsStarted로 나눈다.
     * activeMembers는 그날 인증된 요청을 보낸 회원 수이고, 기록을 시작한 날 전에는 0이다
     */
    record Day(LocalDate date, long signups, long withdrawals, long activeMembers, long interviewsStarted,
            long interviewsCompleted) {
    }

    /**
     * activeMembers: 기간 중 하루라도 활성인 회원, returningMembers: 그중 이틀 이상 활성인 회원,
     * interviewers: 활성 회원 중 기간 안에 면접을 시작한 회원.
     * companyTypes·statuses: 기간 안에 시작한 회차를 회사 유형(PRIVATE·PUBLIC)·상태별로 센 수.
     * interviewTypes: 그 회차의 섹션을 면접 유형별로 센 수.
     * startsByWeekdayHour: 한국 시간 [요일 월=0..일=6][시 0..23]별 면접 시작 수
     */
    record Summary(long activeMembers, long returningMembers, long interviewers, Map<String, Long> companyTypes,
            Map<String, Long> interviewTypes, Map<String, Long> statuses, List<List<Long>> startsByWeekdayHour) {
    }
}
