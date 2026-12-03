package com.likelion.answerfit.interview.adapter.in.scheduling;

import java.time.Clock;
import java.time.Duration;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.interview.application.port.out.InterviewStore;

import lombok.extern.slf4j.Slf4j;

/** 문제은행 질문 음성은 같은 문장이면 다시 쓰지만 끝없이 쌓이지 않게 오래된 것을 지운다. 다시 필요하면 새로 만든다. */
@Component
@Slf4j
public class QuestionSpeechCleanupWorker {

    static final Duration KEEP = Duration.ofDays(30);

    private final InterviewStore store;
    private final Clock clock;

    public QuestionSpeechCleanupWorker(InterviewStore store) {
        this.store = store;
        this.clock = Clock.systemUTC();
    }

    @Scheduled(cron = "${answerfit.interview.speech-cleanup-cron:0 30 4 * * *}", zone = "Asia/Seoul")
    public void cleanup() {
        int deleted = store.deleteSpeechesBefore(clock.instant().minus(KEEP));
        if (deleted > 0) log.info("오래된 질문 음성 {}개를 지웠다", deleted);
    }
}
