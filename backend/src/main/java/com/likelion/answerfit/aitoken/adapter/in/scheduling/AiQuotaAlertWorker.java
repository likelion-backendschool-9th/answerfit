package com.likelion.answerfit.aitoken.adapter.in.scheduling;

import org.springframework.scheduling.annotation.Scheduled;

import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort.LlmStatusUnavailable;
import com.likelion.answerfit.aitoken.application.service.AiQuotaAlertService;

import lombok.extern.slf4j.Slf4j;

/** 1분마다 AI 서버의 제공자 상태를 보고 새 소진 장애를 관리자에게 알린다. */
@Slf4j
public class AiQuotaAlertWorker {

    private final AiQuotaAlertService alerts;
    private final boolean notify;

    public AiQuotaAlertWorker(AiQuotaAlertService alerts, boolean notify) {
        this.alerts = alerts;
        this.notify = notify;
    }

    @Scheduled(fixedDelayString = "${answerfit.ai-token.alert-delay-ms:60000}")
    public void run() {
        try {
            int alerted = alerts.check(notify);
            if (alerted > 0) log.warn("AI 제공자 크레딧·한도 소진을 관리자에게 알림: {}건", alerted);
        } catch (LlmStatusUnavailable unavailable) {
            // AI 서버가 꺼져 있으면 면접 쪽 오류로 이미 드러난다. 다음 주기에 다시 본다.
            log.debug("AI 제공자 상태를 읽지 못함");
        }
    }
}
