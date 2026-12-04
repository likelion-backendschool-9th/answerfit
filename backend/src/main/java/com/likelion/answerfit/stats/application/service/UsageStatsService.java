package com.likelion.answerfit.stats.application.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.stats.application.port.in.UsageStatsUseCase;
import com.likelion.answerfit.stats.application.port.out.UsageStatsReadPort;
import com.likelion.answerfit.stats.application.port.out.UsageStatsReadPort.Interview;
import com.likelion.answerfit.user.domain.model.KoreanDate;

@Service
@Transactional(readOnly = true)
public class UsageStatsService implements UsageStatsUseCase {

    static final Set<Integer> RANGES = Set.of(7, 30, 90);

    private final UsageStatsReadPort reads;
    private final Clock clock;

    @Autowired
    public UsageStatsService(UsageStatsReadPort reads) {
        this(reads, Clock.systemUTC());
    }

    UsageStatsService(UsageStatsReadPort reads, Clock clock) {
        this.reads = reads;
        this.clock = clock;
    }

    @Override
    public List<Day> usage(int days) {
        if (!RANGES.contains(days)) throw new CustomException(ErrorCode.INVALID_INPUT, "기간은 7·30·90일 중에서 골라 주세요.");
        LocalDate today = KoreanDate.today(clock);
        LocalDate first = today.minusDays(days - 1L);
        Instant from = first.atStartOfDay(KoreanDate.ZONE).toInstant();
        Map<LocalDate, Long> signups = perDay(reads.signupsSince(from), at -> at);
        Map<LocalDate, Long> withdrawals = perDay(reads.withdrawalsSince(from), at -> at);
        Map<LocalDate, Long> active = reads.activeMembersSince(first);
        List<Interview> interviews = reads.interviewsSince(from);
        Map<LocalDate, Long> started = perDay(interviews, Interview::startedAt);
        Map<LocalDate, Long> completed = perDay(interviews.stream().filter(Interview::completed).toList(), Interview::startedAt);
        List<Day> result = new ArrayList<>(days);
        for (LocalDate day = first; !day.isAfter(today); day = day.plusDays(1)) {
            result.add(new Day(day, signups.getOrDefault(day, 0L), withdrawals.getOrDefault(day, 0L),
                    active.getOrDefault(day, 0L), started.getOrDefault(day, 0L), completed.getOrDefault(day, 0L)));
        }
        return result;
    }

    // shortcut: 기간 안의 행을 모두 읽어 자바에서 날짜로 묶는다. 90일 면접이 수십만 건이 되면 SQL에서 묶는다
    private static <T> Map<LocalDate, Long> perDay(List<T> rows, Function<T, Instant> at) {
        return rows.stream().collect(Collectors.groupingBy(row -> LocalDate.ofInstant(at.apply(row), KoreanDate.ZONE),
                Collectors.counting()));
    }
}
