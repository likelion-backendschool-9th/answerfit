package com.likelion.answerfit.errorlog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.likelion.answerfit.errorlog.application.port.out.ErrorLogStore;
import com.likelion.answerfit.errorlog.application.port.out.ErrorLogStore.Entry;
import com.likelion.answerfit.errorlog.application.service.ErrorLogService;

class ErrorLogAlertTest {

    private Instant now = Instant.parse("2026-12-05T03:00:00Z");
    private final List<Long> alerted = new ArrayList<>();
    private boolean failing;
    private final Clock clock = new Clock() {
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    };
    private final ErrorLogService service = new ErrorLogService(mock(ErrorLogStore.class), null, (hour, at) -> {
        if (failing) throw new IllegalStateException("db");
        alerted.add(hour);
    }, clock);

    private static Entry entry(String level) {
        return new Entry(Instant.parse("2026-12-05T03:00:00Z"), "BACKEND", level, "app.x", "로그", null, null, null);
    }

    @Test
    void ERROR가_저장되면_한_시간에_한_번까지_알린다() {
        service.save(List.of(entry("WARN")));
        service.save(List.of(entry("WARN"), entry("ERROR")));
        now = Instant.parse("2026-12-05T03:59:59Z");
        service.save(List.of(entry("ERROR")));
        now = Instant.parse("2026-12-05T04:00:00Z");
        service.save(List.of(entry("ERROR")));

        long hour = Instant.parse("2026-12-05T03:00:00Z").getEpochSecond() / 3600;
        assertThat(alerted).containsExactly(hour, hour + 1);
    }

    @Test
    void 알리지_못하면_같은_시의_다음_ERROR에서_다시_알린다() {
        failing = true;
        service.save(List.of(entry("ERROR")));
        failing = false;
        service.save(List.of(entry("ERROR")));

        assertThat(alerted).hasSize(1);
    }
}
