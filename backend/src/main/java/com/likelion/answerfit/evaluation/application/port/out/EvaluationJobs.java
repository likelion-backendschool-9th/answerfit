package com.likelion.answerfit.evaluation.application.port.out;

import java.time.Instant;
import java.util.Optional;

import com.likelion.answerfit.evaluation.application.port.out.EvaluationClient.SectionInput;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationClient.ThreadInput;

import tools.jackson.databind.JsonNode;

/** 평가 작업의 저장소. 외부 호출 중에는 잠금을 잡지 않고, 저장할 때 토큰과 회차 상태를 다시 확인한다. */
public interface EvaluationJobs {

    /** 분석 중인 회차의 질문마다 평가 행을 만든다. */
    void prepare();

    /** 처리할 스레드 하나를 가져온다. input이 null이면 메인 질문에 답이 없다. */
    Optional<ThreadClaim> claimThread(Instant now);

    /** result가 null이면 평가할 수 없는 스레드로 저장한다. fit은 경험 적합도 응답이고 없으면 null이다. */
    void complete(ThreadClaim claim, JsonNode result, JsonNode fit);

    /** 판정하지 못한 스레드는 점수 없이 끝내되 보충 실패 표시를 남겨 회차 재분석 시 다시 시도한다. */
    void skip(ThreadClaim claim, String message);

    /** 현재 소유 작업·분석 중 회차에만 보충 판정을 저장한다. 소유권·상태가 바뀌면 false다. */
    boolean saveJudgment(ThreadClaim claim, long questionId, String precheck, JsonNode meta);

    void retryAt(ThreadClaim claim, Instant at);

    /** 스레드를 실패로 두고 회차를 ANALYSIS_FAILED로 바꾼다. */
    void fail(ThreadClaim claim, String message);

    /** 스레드가 모두 끝났고 점수를 기록하지 않은 섹션 하나. input이 null이면 AI 판정을 받은 스레드가 없다. */
    Optional<SectionClaim> nextSection();

    void recordSection(SectionClaim claim, JsonNode result);

    void failSession(long sessionId);

    RetryResult retry(long memberId, long sessionId);

    enum RetryResult { RETRIED, NOT_OWNED, NOT_FAILED }

    record ThreadClaim(long mainQuestionId, String token, int attempt, ThreadInput input) {}

    record SectionClaim(long sessionId, long interviewId, SectionInput input) {}
}
