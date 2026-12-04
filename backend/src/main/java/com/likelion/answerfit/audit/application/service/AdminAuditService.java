package com.likelion.answerfit.audit.application.service;

import java.time.Clock;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.audit.application.port.in.AdminAuditUseCase;
import com.likelion.answerfit.audit.application.port.in.RecordAdminAction;
import com.likelion.answerfit.audit.application.port.out.AdminAuditStore;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;

/** docs/backend/audit/README.md */
@Service
public class AdminAuditService implements RecordAdminAction, AdminAuditUseCase {

    static final int MAX_PAGE_SIZE = 100;
    /** 표시 이름·사유·요약은 이만큼만 남긴다. 표의 열 길이와 같다 */
    static final int TEXT_MAX = 300;
    static final Duration RETENTION = Duration.ofDays(365);

    private final AdminAuditStore store;
    private final Clock clock;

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

    /** code point 기준으로 자른다. 한글·이모지가 반으로 갈리지 않게 한다 */
    static String cut(String value) {
        if (value == null || value.codePointCount(0, value.length()) <= TEXT_MAX) return value;
        return value.substring(0, value.offsetByCodePoints(0, TEXT_MAX - 1)) + "…";
    }
}
