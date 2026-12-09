package com.likelion.answerfit.global.search;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 코드 안 동의어 사전. 묶음의 첫 말이 대표어다. 말은 SearchKeyword.normalize를 거친 형태(소문자, 공백 없음)로 적는다.
 * 사전 말과 견줄 때는 한글을 두벌식 자판 글쇠 순서로 풀어서 보므로, 영문 자판으로 친 한글과 자모 오타도 같은 말로 잡힌다.
 */
final class SearchDictionary {

    record Match(List<String> group) {}

    private static final List<List<String>> GROUPS = List.of(
            List.of("데이터베이스", "db", "디비", "database"),
            List.of("운영체제", "os", "operatingsystem", "오에스"),
            List.of("네트워크", "network", "네트웍"),
            List.of("자료구조", "datastructure"),
            List.of("알고리즘", "algorithm"),
            List.of("트랜잭션", "transaction", "트랜젝션"),
            List.of("인덱스", "index"),
            List.of("정규화", "normalization"),
            List.of("프로세스", "process"),
            List.of("스레드", "thread", "쓰레드"),
            List.of("교착상태", "deadlock", "데드락"),
            List.of("가상메모리", "virtualmemory"),
            List.of("캐시", "cache", "캐쉬"),
            List.of("객체지향", "oop", "objectoriented"),
            List.of("자바스크립트", "javascript", "js"),
            List.of("타입스크립트", "typescript", "ts"),
            List.of("자바", "java"),
            List.of("파이썬", "python"),
            List.of("스프링", "spring"),
            List.of("스프링부트", "springboot"),
            List.of("리액트", "react"),
            List.of("쿠버네티스", "kubernetes", "k8s"),
            List.of("도커", "docker"),
            List.of("레디스", "redis"),
            List.of("에이피아이", "api"),
            List.of("가비지컬렉션", "garbagecollection", "gc", "가비지콜렉션"),
            List.of("비동기", "asynchronous", "async"),
            List.of("컴퓨터구조", "computerarchitecture"),
            List.of("클라우드", "cloud"),
            List.of("마이크로서비스", "msa", "microservice"),
            List.of("로드밸런서", "loadbalancer", "로드밸런싱", "loadbalancing"),
            List.of("인증", "authentication"),
            List.of("인가", "authorization"),
            List.of("보안", "security"),
            List.of("sql", "에스큐엘", "시퀄"),
            List.of("nosql", "노에스큐엘"),
            List.of("테스트", "test", "테스팅", "testing"),
            List.of("협업", "collaboration", "팀워크", "teamwork"),
            List.of("리더십", "leadership", "리더쉽"),
            List.of("커뮤니케이션", "communication", "소통"),
            List.of("프로젝트", "project", "플젝"));

    private SearchDictionary() {
    }

    /** 가장 가까운 사전 말이 든 묶음. 정확히 같으면 바로, 아니면 글쇠 편집 거리가 허용 범위 안일 때만 */
    static Match find(String typed) {
        List<String> queries = typed.matches("[a-z]+") ? List.of(keys(typed), fromQwerty(typed)) : List.of(keys(typed));
        List<String> best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (List<String> group : GROUPS) {
            for (String term : group) {
                String key = KEYS.get(term);
                for (String query : queries) {
                    int distance = distance(query, key);
                    if (distance <= allowed(Math.min(query.length(), key.length())) && distance < bestDistance) {
                        bestDistance = distance;
                        best = group;
                    }
                }
            }
        }
        return best == null ? null : new Match(best);
    }

    /** 짧은 말은 정확히 같아야 한다. 오타 하나로 다른 말이 되기 쉬워서다 */
    static int allowed(int keyLength) {
        if (keyLength < 5) return 0;
        return keyLength < 9 ? 1 : 2;
    }

    private static final String CHO = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ";
    private static final String[] JUNG = {"ㅏ", "ㅐ", "ㅑ", "ㅒ", "ㅓ", "ㅔ", "ㅕ", "ㅖ", "ㅗ", "ㅗㅏ", "ㅗㅐ", "ㅗㅣ", "ㅛ",
            "ㅜ", "ㅜㅓ", "ㅜㅔ", "ㅜㅣ", "ㅠ", "ㅡ", "ㅡㅣ", "ㅣ"};
    private static final String[] JONG = {"", "ㄱ", "ㄲ", "ㄱㅅ", "ㄴ", "ㄴㅈ", "ㄴㅎ", "ㄷ", "ㄹ", "ㄹㄱ", "ㄹㅁ", "ㄹㅂ",
            "ㄹㅅ", "ㄹㅌ", "ㄹㅍ", "ㄹㅎ", "ㅁ", "ㅂ", "ㅂㅅ", "ㅅ", "ㅆ", "ㅇ", "ㅈ", "ㅊ", "ㅋ", "ㅌ", "ㅍ", "ㅎ"};
    // 홀로 쓴 겹자모(ㅘ, ㄳ 등)도 글쇠로 푼다
    private static final Map<Character, String> COMPOUND = Map.ofEntries(
            Map.entry('ㅘ', "ㅗㅏ"), Map.entry('ㅙ', "ㅗㅐ"), Map.entry('ㅚ', "ㅗㅣ"), Map.entry('ㅝ', "ㅜㅓ"),
            Map.entry('ㅞ', "ㅜㅔ"), Map.entry('ㅟ', "ㅜㅣ"), Map.entry('ㅢ', "ㅡㅣ"), Map.entry('ㄳ', "ㄱㅅ"),
            Map.entry('ㄵ', "ㄴㅈ"), Map.entry('ㄶ', "ㄴㅎ"), Map.entry('ㄺ', "ㄹㄱ"), Map.entry('ㄻ', "ㄹㅁ"),
            Map.entry('ㄼ', "ㄹㅂ"), Map.entry('ㄽ', "ㄹㅅ"), Map.entry('ㄾ', "ㄹㅌ"), Map.entry('ㄿ', "ㄹㅍ"),
            Map.entry('ㅀ', "ㄹㅎ"), Map.entry('ㅄ', "ㅂㅅ"));
    // 검색어를 소문자로 바꾸므로 Shift로 치는 쌍자음·ㅒㅖ는 기본 글쇠로 모은다
    private static final String SHIFTED = "ㄲㄸㅃㅆㅉㅒㅖ";
    private static final String UNSHIFTED = "ㄱㄷㅂㅅㅈㅐㅔ";
    // a~z 자리의 두벌식 자모
    private static final String QWERTY = "ㅁㅠㅊㅇㄷㄹㅎㅗㅑㅓㅏㅣㅡㅜㅐㅔㅂㄱㄴㅅㅕㅍㅈㅌㅛㅋ";
    // 사전 말 → 글쇠 열. 위 표를 쓰므로 표 뒤에 둔다
    private static final Map<String, String> KEYS = GROUPS.stream().flatMap(List::stream).distinct()
            .collect(Collectors.toMap(term -> term, SearchDictionary::keys));

    /** 한글 음절을 두벌식 글쇠 순서로 푼다. 한글이 아닌 글자는 그대로 둔다 */
    static String keys(String text) {
        StringBuilder keys = new StringBuilder();
        for (char ch : text.toCharArray()) {
            if (ch >= '가' && ch <= '힣') {
                int index = ch - '가';
                keys.append(CHO.charAt(index / 588)).append(JUNG[index % 588 / 28]).append(JONG[index % 28]);
            } else {
                keys.append(COMPOUND.getOrDefault(ch, String.valueOf(ch)));
            }
        }
        return fold(keys);
    }

    /** 영문 자판으로 친 글쇠를 두벌식 자모로 바꾼다 */
    static String fromQwerty(String typed) {
        StringBuilder keys = new StringBuilder();
        for (char ch : typed.toCharArray()) keys.append(QWERTY.charAt(ch - 'a'));
        return fold(keys);
    }

    private static String fold(StringBuilder keys) {
        for (int index = 0; index < keys.length(); index++) {
            int shifted = SHIFTED.indexOf(keys.charAt(index));
            if (shifted >= 0) keys.setCharAt(index, UNSHIFTED.charAt(shifted));
        }
        return keys.toString();
    }

    static int distance(String left, String right) {
        int[] previous = new int[right.length() + 1];
        int[] current = new int[right.length() + 1];
        for (int column = 0; column <= right.length(); column++) previous[column] = column;
        for (int row = 1; row <= left.length(); row++) {
            current[0] = row;
            for (int column = 1; column <= right.length(); column++) {
                int cost = left.charAt(row - 1) == right.charAt(column - 1) ? 0 : 1;
                current[column] = Math.min(Math.min(current[column - 1], previous[column]) + 1, previous[column - 1] + cost);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[right.length()];
    }
}
