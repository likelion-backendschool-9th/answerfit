package com.likelion.answerfit.errorlog.application.service;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import com.likelion.answerfit.errorlog.application.port.in.ErrorLogUseCase;
import com.likelion.answerfit.errorlog.application.port.out.AiErrorLogPort;
import com.likelion.answerfit.errorlog.application.port.out.ErrorAlertPort;
import com.likelion.answerfit.errorlog.application.port.out.ErrorLogStore;
import com.likelion.answerfit.errorlog.application.port.out.ErrorLogStore.Entry;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class ErrorLogService implements ErrorLogUseCase {

    /** 이보다 오래된 로그는 지운다 */
    public static final Duration RETENTION = Duration.ofDays(14);
    public static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> LEVELS = Set.of("WARN", "ERROR");
    private static final Set<String> SOURCES = Set.of("BACKEND", "AI");

    private final ErrorLogStore store;
    private final AiErrorLogPort ai;
    private final ErrorAlertPort alert;
    private final Clock clock;
    // 마지막으로 관리자에게 알린 시(epoch 시간). 한 시간에 한 번까지만 알린다
    private final AtomicLong alertedHour = new AtomicLong(-1);

    public ErrorLogService(ErrorLogStore store, AiErrorLogPort ai, Clock clock) {
        this(store, ai, (hour, at) -> {}, clock);
    }

    /** ai가 null이면 AI 서버 연결이 꺼져 있어 Spring 로그만 모은다 */
    public ErrorLogService(ErrorLogStore store, AiErrorLogPort ai, ErrorAlertPort alert, Clock clock) {
        this.store = store;
        this.ai = ai;
        this.alert = alert;
        this.clock = clock;
    }

    @Override
    public Page search(Query query) {
        if (query.page() < 1 || query.pageSize() < 1 || query.pageSize() > MAX_PAGE_SIZE) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "page는 1 이상, pageSize는 1~" + MAX_PAGE_SIZE + "이에요.");
        }
        if (query.level() != null && !LEVELS.contains(query.level())) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "level은 WARN·ERROR 중 하나예요.");
        }
        if (query.source() != null && !SOURCES.contains(query.source())) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "source는 BACKEND·AI 중 하나예요.");
        }
        // to는 끝을 포함하지 않는 시각이라 같으면 비어 있는 범위다
        if (query.from() != null && query.to() != null && !query.from().isBefore(query.to())) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "시작일이 종료일보다 늦어요.");
        }
        return store.search(query);
    }

    /** Spring이 모아 둔 로그를 저장하고, ERROR가 있으면 관리자에게 알린다 */
    public void save(List<Entry> entries) {
        if (entries.isEmpty()) return;
        store.saveAll(entries);
        if (entries.stream().anyMatch(entry -> "ERROR".equals(entry.level()))) alertAdmins();
    }

    private void alertAdmins() {
        long hour = clock.instant().getEpochSecond() / 3600;
        long previous = alertedHour.get();
        if (previous == hour || !alertedHour.compareAndSet(previous, hour)) return;
        try {
            alert.alert(hour, clock.instant());
        } catch (RuntimeException failure) {
            // 로그는 이미 저장했다. 다음 ERROR에서 다시 알린다
            alertedHour.compareAndSet(hour, previous);
            log.warn("오류 알림을 보내지 못함: {}", failure.getClass().getSimpleName());
        }
    }

    /** AI 서버에서 새 로그를 읽어 저장하고 저장한 수를 돌려준다. 보관 기간이 지난 것은 버린다 */
    public int pullAi() {
        if (ai == null) return 0;
        var cursor = store.lastAiCursor();
        var cutoff = clock.instant().minus(RETENTION);
        var fresh = ai.after(cursor.map(ErrorLogStore.AiCursor::bootId).orElse(""),
                cursor.map(ErrorLogStore.AiCursor::seq).orElse(0L)).stream()
                .filter(entry -> entry.at().isAfter(cutoff)).toList();
        save(fresh);
        return fresh.size();
    }

    public int purge() {
        return store.deleteBefore(clock.instant().minus(RETENTION));
    }
}
