package com.likelion.answerfit.user.adapter.in.scheduling;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.user.application.port.in.RecordMemberActivity;

import lombok.extern.slf4j.Slf4j;

/** 매일 새벽 보관 기간(90일)이 지난 일별 활성 기록을 지운다. 실패하면 남은 것은 다음 날 지운다. docs/backend/stats/README.md */
@Slf4j
@Component
@ConditionalOnProperty(name = "answerfit.retention.purge-enabled", havingValue = "true", matchIfMissing = true)
public class DailyActivityPurgeWorker {

    private final RecordMemberActivity target;

    public DailyActivityPurgeWorker(RecordMemberActivity target) {
        this.target = target;
    }

    @Scheduled(cron = "0 30 4 * * *", zone = "Asia/Seoul")
    public void purge() {
        try {
            log.info("보관 기간이 지난 일별 활성 기록 {}건을 지움", target.purgeExpired());
        } catch (RuntimeException failure) {
            log.warn("지난 일별 활성 기록을 지우지 못함: {}", failure.getClass().getSimpleName());
        }
    }
}
