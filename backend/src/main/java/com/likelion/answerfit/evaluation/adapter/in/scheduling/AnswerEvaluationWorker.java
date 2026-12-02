package com.likelion.answerfit.evaluation.adapter.in.scheduling;

import java.util.concurrent.RejectedExecutionException;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.evaluation.application.port.in.AnswerEvaluationUseCase;

import lombok.extern.slf4j.Slf4j;

/** 스레드 판정은 90초까지 걸려 예약 작업 스레드를 막지 않도록 전용 실행기에서 돌린다. */
@Slf4j
@Component
@ConditionalOnProperty(name = "answerfit.evaluation.ai.enabled", havingValue = "true")
public class AnswerEvaluationWorker {

    private final AnswerEvaluationUseCase evaluations;
    private final TaskExecutor executor;

    public AnswerEvaluationWorker(AnswerEvaluationUseCase evaluations,
            @Qualifier("answerEvaluationExecutor") TaskExecutor executor) {
        this.evaluations = evaluations;
        this.executor = executor;
    }

    @Scheduled(fixedDelayString = "${answerfit.evaluation.poll-delay-ms:3000}")
    public void runDue() {
        try {
            executor.execute(this::drain);
        } catch (RejectedExecutionException busy) {
            // 실행기가 모두 일하고 있다. 다음 주기에 다시 시도한다.
        }
    }

    private void drain() {
        try {
            while (evaluations.runOnce()) {
                // 할 일이 없을 때까지 이어서 처리한다.
            }
        } catch (RuntimeException failure) {
            // 답변 원문이 메시지에 섞일 수 있어 예외 종류만 남긴다.
            log.error("answer evaluation failed: {}", failure.getClass().getName());
        }
    }
}
