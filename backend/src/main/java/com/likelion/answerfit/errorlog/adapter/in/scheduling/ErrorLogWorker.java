package com.likelion.answerfit.errorlog.adapter.in.scheduling;

import org.springframework.scheduling.annotation.Scheduled;

import com.likelion.answerfit.errorlog.adapter.in.logging.ErrorLogAppender;
import com.likelion.answerfit.errorlog.application.port.out.AiErrorLogPort.AiErrorLogUnavailable;
import com.likelion.answerfit.errorlog.application.service.ErrorLogService;

import lombok.extern.slf4j.Slf4j;

/** 모아 둔 Spring 로그를 저장하고, AI 서버 로그를 읽어 오고, 14일이 지난 로그를 지운다 */
@Slf4j
public class ErrorLogWorker {

    private final ErrorLogAppender appender;
    private final ErrorLogService logs;

    public ErrorLogWorker(ErrorLogAppender appender, ErrorLogService logs) {
        this.appender = appender;
        this.logs = logs;
    }

    @Scheduled(fixedDelayString = "${answerfit.error-log.flush-delay-ms:5000}")
    public void flush() {
        var entries = appender.drain();
        try {
            logs.save(entries);
        } catch (RuntimeException failure) {
            // 이 패키지의 로그는 모으지 않으므로 다시 저장하려 돌지 않는다. 이번 묶음은 버린다.
            log.warn("오류 로그 {}건을 저장하지 못함: {}", entries.size(), failure.getClass().getSimpleName());
        }
    }

    @Scheduled(fixedDelayString = "${answerfit.error-log.ai-delay-ms:60000}")
    public void pullAi() {
        try {
            logs.pullAi();
        } catch (AiErrorLogUnavailable unavailable) {
            // AI 서버가 꺼져 있으면 면접 쪽 오류로 이미 드러난다. 남은 로그는 다음 주기에 읽는다.
            log.debug("AI 서버 오류 로그를 읽지 못함");
        } catch (RuntimeException failure) {
            log.warn("AI 서버 오류 로그를 저장하지 못함: {}", failure.getClass().getSimpleName());
        }
    }

    @Scheduled(fixedDelayString = "${answerfit.error-log.purge-delay-ms:3600000}")
    public void purge() {
        try {
            logs.purge();
        } catch (RuntimeException failure) {
            log.warn("지난 오류 로그를 지우지 못함: {}", failure.getClass().getSimpleName());
        }
    }
}
