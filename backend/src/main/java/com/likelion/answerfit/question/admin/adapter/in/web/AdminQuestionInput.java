package com.likelion.answerfit.question.admin.adapter.in.web;

import java.util.List;
import com.likelion.answerfit.question.admin.domain.AdminQuestionRules;
import com.likelion.answerfit.question.entity.Category;
import com.likelion.answerfit.question.entity.QuestionMajor;

/** 기존 HTTP 입력 계약을 내부 규칙과 연결한다. */
public final class AdminQuestionInput {
    public static final int ANSWER_MAX = AdminQuestionRules.ANSWER_MAX;
    public static final int HINT_MAX = AdminQuestionRules.HINT_MAX;
    public static final int REASON_MAX = AdminQuestionRules.REASON_MAX;
    public static final int KEYWORD_MAX = AdminQuestionRules.KEYWORD_MAX;
    public static final int KEYWORD_COUNT_MAX = AdminQuestionRules.KEYWORD_COUNT_MAX;
    public static final int REPORT_SELECTION_MAX = AdminQuestionRules.REPORT_SELECTION_MAX;
    private AdminQuestionInput() {}
    public static String content(String value) { return AdminQuestionRules.content(value); }
    public static String modelAnswer(String value) { return AdminQuestionRules.modelAnswer(value); }
    public static String hint(String value) { return AdminQuestionRules.hint(value); }
    public static String reason(String value) { return AdminQuestionRules.reason(value); }
    public static List<String> keywords(List<String> values) { return AdminQuestionRules.keywords(values); }
    public static List<Long> reportIds(Long id, List<Long> values) { return AdminQuestionRules.reportIds(id, values); }
    public static void requireRevision(long current, Long expected) { AdminQuestionRules.requireRevision(current, expected); }
    public static void requireCategory(QuestionMajor major, Category category) {
        if (major != null && category != null && category.getMajor() == null) {
            throw new AdminQuestionRules.RuleViolation(AdminQuestionRules.Kind.ADMIN_INVALID_CATEGORY, null, null);
        }
        AdminQuestionRules.requireCategory(toMajor(major), category == null ? null : toMajor(category.getMajor()));
    }

    private static AdminQuestionRules.Major toMajor(QuestionMajor major) {
        if (major == null) return null;
        return switch (major) {
            case CS -> AdminQuestionRules.Major.CS;
            case PERSONALITY -> AdminQuestionRules.Major.PERSONALITY;
        };
    }
}
