package com.likelion.answerfit.global.search;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 검색어 하나를 비슷한 말까지 넓힌다. 사전에 있는 말이면 동의어, 한영 자판을 잘못 두고 친 글자,
 * 자모 한두 개가 틀린 오타를 같은 말로 본다. terms 중 하나라도 들어 있으면 찾은 것으로 본다.
 *
 * @param terms        소문자·공백 없는 검색어들. 첫 번째는 사용자가 친 그대로다. 비면 검색하지 않는다
 * @param interpreted  사전에서 찾은 대표어. 친 말과 같거나 못 찾으면 null
 */
public record SearchKeyword(List<String> terms, String interpreted) {

    // 브라우저 trim()과 /\s/가 사용하는 집합. DB 검색에서도 같은 문자를 제거한다.
    public static final String WHITESPACE = "\t\n\u000B\f\r        "
            + "          　﻿";

    public static final SearchKeyword EMPTY = new SearchKeyword(List.of(), null);

    public boolean isEmpty() {
        return terms.isEmpty();
    }

    /** 공백을 지운 text에 terms 중 하나가 들어 있는지. DB 대신 메모리에서 거를 때 쓴다 */
    public boolean matches(String... texts) {
        for (String text : texts) {
            if (text == null) continue;
            String value = normalize(text);
            if (terms.stream().anyMatch(value::contains)) return true;
        }
        return false;
    }

    /** LIKE 파라미터. ! % _ 를 '!'로 이스케이프하고 앞뒤에 %를 붙인다 */
    public static String likePattern(String term) {
        return "%" + term.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }

    public static String normalize(String value) {
        if (value == null) return "";
        StringBuilder normalized = new StringBuilder(value.length());
        value.toLowerCase(Locale.ROOT).codePoints()
                .filter(codePoint -> WHITESPACE.indexOf(codePoint) < 0)
                .forEach(normalized::appendCodePoint);
        return normalized.toString();
    }

    // shortcut: 검색어 전체를 한 단어로 본다("DB 인덱스"는 넓히지 않음), 여러 단어 검색이 필요해지면 단어별 OR을 AND로 묶는다.
    public static SearchKeyword of(String raw) {
        String typed = normalize(raw);
        if (typed.isEmpty()) return EMPTY;
        SearchDictionary.Match match = SearchDictionary.find(typed);
        if (match == null) return new SearchKeyword(List.of(typed), null);
        Set<String> terms = new LinkedHashSet<>();
        terms.add(typed);
        terms.addAll(match.group());
        String head = match.group().getFirst();
        return new SearchKeyword(List.copyOf(terms), head.equals(typed) ? null : head);
    }
}
