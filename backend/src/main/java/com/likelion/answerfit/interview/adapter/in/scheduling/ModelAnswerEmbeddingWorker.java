package com.likelion.answerfit.interview.adapter.in.scheduling;

import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.interview.application.port.out.InterviewAi;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.AiFailure;
import com.likelion.answerfit.interview.application.port.out.InterviewStore;

import lombok.extern.slf4j.Slf4j;

/**
 * 임베딩이 없거나 모범답안이 바뀐 승인 CS 질문의 모범답안을 임베딩해 저장한다.
 * 등록·수정·AI 생성 어느 경로로 모범답안이 바뀌어도 다음 실행에서 채우고, 처음 켜면 기존 질문을 모두 채운다.
 */
@Component
@ConditionalOnProperty(name = "answerfit.interview.ai.enabled", havingValue = "true")
@Slf4j
public class ModelAnswerEmbeddingWorker {

    // AI 서버 /embeddings가 한 번에 받는 문장 수 상한과 같다.
    static final int BATCH = 100;

    private final InterviewStore store;
    private final InterviewAi ai;

    public ModelAnswerEmbeddingWorker(InterviewStore store, InterviewAi ai) {
        this.store = store;
        this.ai = ai;
    }

    @Scheduled(fixedDelayString = "${answerfit.interview.embedding-delay-ms:60000}")
    public void fill() {
        var stale = store.staleModelAnswers(BATCH);
        if (stale.isEmpty()) return;
        try {
            var result = ai.embedModelAnswers(UUID.randomUUID().toString(),
                    stale.stream().map(InterviewStore.ModelAnswer::text).toList());
            store.saveModelAnswerEmbeddings(stale, result);
        } catch (AiFailure failure) {
            // 유사도는 저장한 임베딩이 없어도 AI 서버가 다시 만들어 잴 수 있다. 다음 실행에서 다시 한다.
            log.warn("모범답안 임베딩을 만들지 못함: {}개", stale.size());
        }
    }
}
