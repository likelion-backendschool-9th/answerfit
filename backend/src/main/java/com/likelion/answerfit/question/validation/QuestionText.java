package com.likelion.answerfit.question.validation;

import com.likelion.answerfit.global.search.SearchKeyword;

public final class QuestionText {

    // 브라우저 trim()과 /\s/가 사용하는 집합. DB 검색에서도 같은 문자를 제거한다.
    public static final String SEARCH_WHITESPACE = SearchKeyword.WHITESPACE;

    private QuestionText() {
    }

    // 브라우저의 String.trim()과 같은 공백·줄바꿈·BOM만 양 끝에서 제거한다.
    public static String trim(String value) {
        if (value == null) {
            return null;
        }
        int start = 0;
        int end = value.length();
        while (start < end && isTrimmed(value.codePointAt(start))) {
            start += Character.charCount(value.codePointAt(start));
        }
        while (end > start && isTrimmed(value.codePointBefore(end))) {
            end -= Character.charCount(value.codePointBefore(end));
        }
        return value.substring(start, end);
    }

    public static String normalizeSearch(String value) {
        return SearchKeyword.normalize(value);
    }

    private static boolean isTrimmed(int codePoint) {
        return SEARCH_WHITESPACE.indexOf(codePoint) >= 0;
    }
}
