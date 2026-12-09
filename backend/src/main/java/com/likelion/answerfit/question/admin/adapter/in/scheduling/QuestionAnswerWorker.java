package com.likelion.answerfit.question.admin.adapter.in.scheduling;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.question.admin.application.port.in.RunQuestionAnswerJob;

@Component
public class QuestionAnswerWorker {

    private final RunQuestionAnswerJob jobs;

    public QuestionAnswerWorker(RunQuestionAnswerJob jobs) {
        this.jobs = jobs;
    }

    @Scheduled(fixedDelayString = "${answerfit.question.ai.poll-delay-ms:3000}")
    public void runNext() {
        jobs.runNext();
    }
}
