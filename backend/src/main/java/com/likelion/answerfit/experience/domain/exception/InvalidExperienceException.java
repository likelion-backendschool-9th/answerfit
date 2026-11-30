package com.likelion.answerfit.experience.domain.exception;

/** 경험 규칙(제목, 기간, 역량 행 수, 길이 제한)을 어겼다 */
public class InvalidExperienceException extends RuntimeException {

    public InvalidExperienceException(String message) {
        super(message);
    }
}
