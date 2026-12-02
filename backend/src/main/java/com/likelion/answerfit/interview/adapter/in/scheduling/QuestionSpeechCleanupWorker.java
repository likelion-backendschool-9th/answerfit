package com.likelion.answerfit.interview.adapter.in.scheduling;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase;

import lombok.extern.slf4j.Slf4j;

/** 하루 한 번 만든 지 30일이 지난 질문 음성을 지운다(#135). 다시 필요하면 새로 만든다. */
@Slf4j
@Component
public class QuestionSpeechCleanupWorker {

    private final InterviewProgressUseCase interviews;

    public QuestionSpeechCleanupWorker(InterviewProgressUseCase interviews) {
        this.interviews = interviews;
    }

    @Scheduled(cron = "${answerfit.interview.speech-cleanup-cron:0 30 4 * * *}", zone = "Asia/Seoul")
    public void run() {
        int deleted = interviews.cleanSpeeches();
        if (deleted > 0) log.info("오래된 질문 음성 {}개를 지움", deleted);
    }
}
