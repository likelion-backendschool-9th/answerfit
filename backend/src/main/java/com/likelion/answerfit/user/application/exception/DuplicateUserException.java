package com.likelion.answerfit.user.application.exception;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;

/** 저장할 때 이메일(DUPLICATE_EMAIL)이나 닉네임(DUPLICATE_NICKNAME)이 이미 쓰이고 있었다 */
public class DuplicateUserException extends CustomException {

    public DuplicateUserException(ErrorCode errorCode) {
        super(errorCode);
    }
}
