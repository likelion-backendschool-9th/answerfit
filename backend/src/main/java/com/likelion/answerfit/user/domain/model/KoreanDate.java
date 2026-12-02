package com.likelion.answerfit.user.domain.model;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

/** 서비스의 날짜 기준은 한국 시간이다. 정지가 풀리는 날, 오늘 로그인 등을 이 날짜로 판단한다 */
public final class KoreanDate {

    public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    private KoreanDate() {
    }

    public static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    public static LocalDate today(Clock clock) {
        return LocalDate.now(clock.withZone(ZONE));
    }
}
