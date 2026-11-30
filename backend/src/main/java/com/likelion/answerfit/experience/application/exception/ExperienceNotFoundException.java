package com.likelion.answerfit.experience.application.exception;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;

/** 없거나 다른 회원의 경험이다. 남의 경험이 있는지 알 수 없게 둘 다 404로 답한다 */
public class ExperienceNotFoundException extends CustomException {

    public ExperienceNotFoundException() {
        super(ErrorCode.EXPERIENCE_NOT_FOUND);
    }
}
