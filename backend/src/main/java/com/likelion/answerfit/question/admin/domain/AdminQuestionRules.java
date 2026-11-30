package com.likelion.answerfit.question.admin.domain;

import java.util.LinkedHashSet;
import java.util.List;


/** 관리자 요청의 공통 정규화·입력 규칙. DB 존재 여부와 변경 권한은 유스케이스에서 확인한다. */
public final class AdminQuestionRules {

    public static final int ANSWER_MAX = 2_000;
    public static final int HINT_MAX = 2_000;
    public static final int REASON_MAX = 300;
    public static final int KEYWORD_MAX = 20;
    public static final int KEYWORD_COUNT_MAX = 10;
    public static final int REPORT_SELECTION_MAX = 100;

    private AdminQuestionRules() {
    }

    public static String content(String value) {
        return requiredText("content", value, 10, 200,
                "질문은 10~200자로 입력해 주세요.");
    }

    public static String modelAnswer(String value) {
        return requiredText("modelAnswer", value, 1, ANSWER_MAX, "모범답안은 1~2,000자로 입력해 주세요.");
    }

    public static String hint(String value) {
        String normalized = trim(value);
        if (normalized == null || normalized.isEmpty()) {
            return null;
        }
        if (length(value) > HINT_MAX) {
            throw invalid("hint", "힌트는 2,000자 이내로 입력해 주세요.");
        }
        return value;
    }

    public static String reason(String value) {
        return requiredText("reason", value, 1, REASON_MAX, "조치 사유는 1~300자로 입력해 주세요.");
    }

    public static List<String> keywords(List<String> values) {
        if (values == null) {
            throw invalid("keywords", "키워드 목록을 전달해 주세요.");
        }
        var unique = new LinkedHashSet<String>();
        for (String value : values) {
            if (value == null) {
                throw invalid("keywords", "키워드에 null을 사용할 수 없습니다.");
            }
            String normalized = trim(value);
            if (normalized.isEmpty()) {
                continue;
            }
            if (length(normalized) > KEYWORD_MAX) {
                throw invalid("keywords", "키워드는 각각 20자 이내로 입력해 주세요.");
            }
            unique.add(normalized);
            if (unique.size() > KEYWORD_COUNT_MAX) {
                throw invalid("keywords", "키워드는 10개 이내로 입력해 주세요.");
            }
        }
        return List.copyOf(unique);
    }

    public static void requireCategory(Major major, Major categoryMajor) {
        if (major == null) {
            throw invalid("major", "대분류를 전달해 주세요.");
        }
        if ((major == Major.CS && categoryMajor == null)
                || (categoryMajor != null && categoryMajor != major)) {
            throw new RuleViolation(Kind.ADMIN_INVALID_CATEGORY, null, null);
        }
    }

    public static List<Long> reportIds(Long anchorId, List<Long> values) {
        if (anchorId == null || anchorId <= 0 || values == null || values.isEmpty()
                || values.size() > REPORT_SELECTION_MAX
                || values.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new RuleViolation(Kind.ADMIN_INVALID_REPORT_SELECTION, null, null);
        }
        List<Long> selected = values.stream().distinct().sorted().toList();
        if (!selected.contains(anchorId)) {
            throw new RuleViolation(Kind.ADMIN_INVALID_REPORT_SELECTION, null, null);
        }
        return selected;
    }

    public static void requireRevision(long currentRevision, Long expectedRevision) {
        if (expectedRevision == null || expectedRevision < 0) {
            throw invalid("expectedRevision", "조회한 질문의 버전을 전달해 주세요.");
        }
        if (currentRevision != expectedRevision) {
            throw new RuleViolation(Kind.ADMIN_REVISION_CONFLICT, null, null);
        }
    }

    private static String requiredText(String field, String value, int min, int max, String message) {
        String normalized = trim(value);
        if (normalized == null || length(normalized) < min || length(normalized) > max) {
            throw invalid(field, message);
        }
        return normalized;
    }

    private static int length(String value) {
        return value.codePointCount(0, value.length());
    }

    private static RuleViolation invalid(String field, String message) {
        return new RuleViolation(Kind.INVALID_INPUT, field, message);
    }

    public enum Major { CS, PERSONALITY }
    public enum Kind { INVALID_INPUT, ADMIN_INVALID_CATEGORY, ADMIN_INVALID_REPORT_SELECTION, ADMIN_REVISION_CONFLICT }
    public static final class RuleViolation extends RuntimeException {
        private final Kind kind;
        private final String field;
        public RuleViolation(Kind kind, String field, String message) { super(message); this.kind = kind; this.field = field; }
        public Kind kind() { return kind; }
        public String field() { return field; }
    }

    private static final String WHITESPACE = "\t\n\u000B\f\r \u00A0\u1680\u2000\u2001\u2002\u2003\u2004"
            + "\u2005\u2006\u2007\u2008\u2009\u200A\u2028\u2029\u202F\u205F\u3000\uFEFF";
    private static String trim(String value) {
        if (value == null) return null;
        int start = 0, end = value.length();
        while (start < end && WHITESPACE.indexOf(value.codePointAt(start)) >= 0) start += Character.charCount(value.codePointAt(start));
        while (end > start && WHITESPACE.indexOf(value.codePointBefore(end)) >= 0) end -= Character.charCount(value.codePointBefore(end));
        return value.substring(start, end);
    }
}
