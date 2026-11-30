package com.likelion.answerfit.experience.domain.model;

import com.likelion.answerfit.experience.domain.exception.InvalidExperienceException;

/** 글 값 다듬기. null은 빈 글로 바꾸고 앞뒤 공백은 지운다 */
final class Text {

    private Text() {
    }

    static String limit(String value, int max, String name) {
        String trimmed = value == null ? "" : value.strip();
        if (trimmed.length() > max) {
            throw new InvalidExperienceException(name + ": " + max + "자까지 적을 수 있습니다.");
        }
        return trimmed;
    }
}
