package com.likelion.answerfit.user.application.exception;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;

/**
 * 저장할 때 유일 조건에 걸렸다. 이메일은 DUPLICATE_EMAIL, 닉네임은 DUPLICATE_NICKNAME,
 * 소셜 계정(제공자 회원번호)은 SERVER_ERROR다. 소셜 계정 충돌은 다시 하면 풀리므로 끝까지 나가면 서버 오류로 본다
 */
public class DuplicateUserException extends CustomException {

    public DuplicateUserException(ErrorCode errorCode) {
        super(errorCode);
    }
}
