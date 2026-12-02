package com.likelion.answerfit.evaluation.application.port.in;

public interface AnswerEvaluationUseCase {

    /** 스레드 하나를 평가하거나, 없으면 섹션 하나를 집계한다. 할 일이 있었으면 true */
    boolean runOnce();

    void retry(long memberId, long sessionId);
}
