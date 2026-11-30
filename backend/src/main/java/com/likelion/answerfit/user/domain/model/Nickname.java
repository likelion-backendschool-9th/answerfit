package com.likelion.answerfit.user.domain.model;

import java.util.regex.Pattern;

/** 닉네임 규칙. 프론트 회원가입, 이메일 가입 요청 검사와 같다 */
public final class Nickname {

    private static final Pattern RULE = Pattern.compile("^[가-힣A-Za-z0-9]{2,12}$");

    private Nickname() {
    }

    /** 2~12자, 한글·영문·숫자 */
    public static boolean isValid(String nickname) {
        return nickname != null && RULE.matcher(nickname).matches();
    }
}
