package com.likelion.answerfit.question.admin.application.exception;

/** 업무 실패를 HTTP 응답과 독립적으로 전달한다. */
public final class AdminQuestionFailure extends RuntimeException {

    public enum Reason {
        QUESTION_NOT_FOUND, REPORT_NOT_FOUND, STATE_CHANGED, REPORT_ALREADY_HANDLED, AI_NOT_CONFIGURED
    }

    private final Reason reason;

    public AdminQuestionFailure(Reason reason) {
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
