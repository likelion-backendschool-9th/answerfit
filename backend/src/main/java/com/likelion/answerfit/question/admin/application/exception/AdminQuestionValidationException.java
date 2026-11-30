package com.likelion.answerfit.question.admin.application.exception;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;

public class AdminQuestionValidationException extends CustomException {
    private final String field;

    public AdminQuestionValidationException(String field, String message) {
        super(ErrorCode.INVALID_INPUT, message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
