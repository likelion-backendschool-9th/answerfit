package com.likelion.answerfit.audit.adapter.in.scheduling;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.audit.application.port.in.AdminAuditUseCase;

import lombok.extern.slf4j.Slf4j;

/** 매일 새벽 보관 기간(1년)이 지난 관리자 이력을 지운다. 실패하면 남은 것은 다음 날 지운다. docs/backend/audit/README.md */
@Slf4j
@Component
@ConditionalOnProperty(name = "answerfit.retention.purge-enabled", havingValue = "true", matchIfMissing = true)
public class AdminAuditPurgeWorker {

    private final AdminAuditUseCase target;

    public AdminAuditPurgeWorker(AdminAuditUseCase target) {
        this.target = target;
    }

    @Scheduled(cron = "0 30 4 * * *", zone = "Asia/Seoul")
    public void purge() {
        try {
            log.info("보관 기간이 지난 관리자 이력 {}건을 지움", target.purgeExpired());
        } catch (RuntimeException failure) {
            log.warn("지난 관리자 이력을 지우지 못함: {}", failure.getClass().getSimpleName());
        }
    }
}
