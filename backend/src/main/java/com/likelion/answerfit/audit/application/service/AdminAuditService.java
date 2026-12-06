package com.likelion.answerfit.audit.application.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.audit.application.port.in.AdminAction;
import com.likelion.answerfit.audit.application.port.in.AdminAuditUseCase;
import com.likelion.answerfit.audit.application.port.in.RecordAdminAction;
import com.likelion.answerfit.audit.application.port.in.RecordAdminRead;
import com.likelion.answerfit.audit.application.port.out.AdminAuditStore;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;

/** docs/backend/audit/README.md */
@Service
public class AdminAuditService implements RecordAdminAction, RecordAdminRead, AdminAuditUseCase {

    static final int MAX_PAGE_SIZE = 100;
    /** 표시 이름·사유·요약은 이만큼만 남긴다. 표의 열 길이와 같다 */
    static final int TEXT_MAX = 300;
    static final Duration RETENTION = Duration.ofDays(365);
    /** 같은 관리자가 같은 목록을 같은 검색 조건으로 쪽을 넘기며 볼 때 한 번만 남긴다 */
    static final Duration THROTTLE = Duration.ofMinutes(10);

    private final AdminAuditStore store;
    private final Clock clock;
    // shortcut: 서버마다 따로 세서 서버가 여러 대면 THROTTLE 안에도 서버 수만큼 남을 수 있다. 정확히 하려면 마지막 기록을 DB에서 본다
    private final Map<String, Instant> lastRead = new ConcurrentHashMap<>();

    @Autowired
    public AdminAuditService(AdminAuditStore store) {
        this(store, Clock.systemUTC());
    }

    AdminAuditService(AdminAuditStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Entry entry) {
        store.save(new Entry(entry.actorId(), entry.action(), cut(entry.targetId()), cut(entry.target()), cut(entry.reason()),
                cut(entry.detail())), clock.instant());
    }

    /** 트랜잭션이 없으면 새로 연다. 읽기 서비스의 읽기 전용 트랜잭션보다 먼저(인터셉터에서) 부른다 */
    @Override
    @Transactional
    public void recordRead(long actorId, AdminAction action, String detail) {
        Instant now = clock.instant();
        String key = actorId + ":" + action + ":" + withoutPaging(detail);
        Instant last = lastRead.get(key);
        if (last != null && last.plus(THROTTLE).isAfter(now)) return;
        store.save(new Entry(actorId, action, null, null, null, cut(detail)), now);
        lastRead.put(key, now);
    }

    @Override
    @Transactional(readOnly = true)
    public Page search(Query query) {
        if (query.page() < 1 || query.pageSize() < 1 || query.pageSize() > MAX_PAGE_SIZE) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "page는 1 이상, pageSize는 1~" + MAX_PAGE_SIZE + "이에요.");
        }
        if (query.from() != null && query.to() != null && !query.from().isBefore(query.to())) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "시작일이 종료일보다 늦어요.");
        }
        return store.search(query);
    }

    @Override
    @Transactional
    public int purgeExpired() {
        return store.deleteBefore(clock.instant().minus(RETENTION));
    }

    /** 쪽 넘김은 같은 열람으로 보고, 검색 조건이 바뀌면 다른 열람으로 본다 */
    static String withoutPaging(String query) {
        if (query == null || query.isEmpty()) return "";
        return Arrays.stream(query.split("&"))
                .filter(pair -> !pair.startsWith("page=") && !pair.startsWith("pageSize=")).sorted()
                .collect(Collectors.joining("&"));
    }

    /** code point 기준으로 자른다. 한글·이모지가 반으로 갈리지 않게 한다 */
    static String cut(String value) {
        if (value == null || value.codePointCount(0, value.length()) <= TEXT_MAX) return value;
        return value.substring(0, value.offsetByCodePoints(0, TEXT_MAX - 1)) + "…";
    }
}
