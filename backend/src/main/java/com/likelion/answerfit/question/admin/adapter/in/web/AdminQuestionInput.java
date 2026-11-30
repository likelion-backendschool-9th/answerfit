package com.likelion.answerfit.question.admin.adapter.in.web;

import java.util.List;
import java.util.function.Supplier;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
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
    public static String content(String value) { return invoke(() -> AdminQuestionRules.content(value)); }
    public static String modelAnswer(String value) { return invoke(() -> AdminQuestionRules.modelAnswer(value)); }
    public static String hint(String value) { return invoke(() -> AdminQuestionRules.hint(value)); }
    public static String reason(String value) { return invoke(() -> AdminQuestionRules.reason(value)); }
    public static List<String> keywords(List<String> values) { return invoke(() -> AdminQuestionRules.keywords(values)); }
    public static List<Long> reportIds(Long id, List<Long> values) { return invoke(() -> AdminQuestionRules.reportIds(id, values)); }
    public static void requireRevision(long current, Long expected) { invoke(() -> { AdminQuestionRules.requireRevision(current, expected); return null; }); }
    public static void requireCategory(QuestionMajor major, Category category) {
        invoke(() -> { AdminQuestionRules.requireCategory(major == null ? null : AdminQuestionRules.Major.valueOf(major.name()),
                category == null ? null : AdminQuestionRules.Major.valueOf(category.getMajor().name())); return null; });
    }
    private static <T> T invoke(Supplier<T> action) {
        try { return action.get(); }
        catch (AdminQuestionRules.RuleViolation e) {
            throw switch (e.kind()) {
                case INVALID_INPUT -> new AdminQuestionValidationException(e.field(), e.getMessage());
                case ADMIN_INVALID_CATEGORY -> new CustomException(ErrorCode.ADMIN_INVALID_CATEGORY);
                case ADMIN_INVALID_REPORT_SELECTION -> new CustomException(ErrorCode.ADMIN_INVALID_REPORT_SELECTION);
                case ADMIN_REVISION_CONFLICT -> new CustomException(ErrorCode.ADMIN_REVISION_CONFLICT);
            };
        }
    }
}
