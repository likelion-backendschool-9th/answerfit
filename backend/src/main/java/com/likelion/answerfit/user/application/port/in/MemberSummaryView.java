package com.likelion.answerfit.user.application.port.in;

/** 관리자 회원 화면 위의 요약. 주는 오늘을 포함한 최근 7일, 날짜는 한국 시간이다 */
public record MemberSummaryView(long joinedThisWeek, long seenToday, long interviewsThisMonth, long releasedThisWeek) {
}
