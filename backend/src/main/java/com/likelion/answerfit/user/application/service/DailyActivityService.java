package com.likelion.answerfit.user.application.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.likelion.answerfit.user.application.port.in.RecordMemberActivity;
import com.likelion.answerfit.user.application.port.out.DailyActivityPort;
import com.likelion.answerfit.user.domain.model.KoreanDate;

/** 요청마다 불리므로 이 서버가 오늘 이미 남긴 회원은 DB에 묻지 않는다 */
@Service
public class DailyActivityService implements RecordMemberActivity {

    static final int RETENTION_DAYS = 90;

    private final DailyActivityPort port;
    private final Clock clock;
    // shortcut: 회원 수만큼 항목이 남는다(하루에 한 번 덮어씀). 회원이 수십만 명이 되면 날짜가 바뀔 때 비운다
    private final Map<Long, LocalDate> marked = new ConcurrentHashMap<>();

    @Autowired
    public DailyActivityService(DailyActivityPort port) {
        this(port, Clock.systemUTC());
    }

    DailyActivityService(DailyActivityPort port, Clock clock) {
        this.port = port;
        this.clock = clock;
    }

    @Override
    public void markActive(long userId) {
        LocalDate today = KoreanDate.today(clock);
        if (today.equals(marked.get(userId))) return;
        port.insertIfAbsent(userId, today);
        marked.put(userId, today);
    }

    @Override
    public int purgeExpired() {
        return port.deleteBefore(KoreanDate.today(clock).minusDays(RETENTION_DAYS - 1L));
    }
}
