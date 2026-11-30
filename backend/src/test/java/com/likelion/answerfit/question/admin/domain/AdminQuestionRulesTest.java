package com.likelion.answerfit.question.admin.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import com.likelion.answerfit.question.validation.QuestionText;
import com.likelion.answerfit.question.validation.QuestionInputLimits;

class AdminQuestionRulesTest {
    @Test
    void 사용자와_관리자_질문_길이와_공백_처리가_일치한다() {
        String minimum = "가".repeat(QuestionInputLimits.CONTENT_MIN);
        String maximum = "가".repeat(QuestionInputLimits.CONTENT_MAX);
        assertThat(AdminQuestionRules.content(minimum)).isEqualTo(minimum);
        assertThat(AdminQuestionRules.content(maximum)).isEqualTo(maximum);
        assertThatThrownBy(() -> AdminQuestionRules.content("가".repeat(QuestionInputLimits.CONTENT_MIN - 1)))
                .isInstanceOf(AdminQuestionRules.RuleViolation.class);
        assertThatThrownBy(() -> AdminQuestionRules.content("가".repeat(QuestionInputLimits.CONTENT_MAX + 1)))
                .isInstanceOf(AdminQuestionRules.RuleViolation.class);
        for (int point = 0; point <= 0xFFFF; point++) {
            if (Character.isSurrogate((char) point)) continue;
            String character = String.valueOf((char) point);
            String padded = character + minimum + character;
            assertThat(AdminQuestionRules.content(padded)).as("U+%04X", point).isEqualTo(QuestionText.trim(padded));
        }
    }

    @Test
    void 질문과_키워드는_유니코드_코드포인트로_검사한다() {
        assertThat(AdminQuestionRules.content("\uFEFF" + "😀".repeat(200) + "\u3000")).isEqualTo("😀".repeat(200));
        assertThatThrownBy(() -> AdminQuestionRules.content("😀".repeat(201)))
                .isInstanceOfSatisfying(AdminQuestionRules.RuleViolation.class, e -> {
                    assertThat(e.kind()).isEqualTo(AdminQuestionRules.Kind.INVALID_INPUT);
                    assertThat(e.field()).isEqualTo("content");
                });
        assertThat(AdminQuestionRules.keywords(List.of(" 기술 ", "기술", "😀"))).containsExactly("기술", "😀");
    }

    @Test
    void 힌트는_원문을_보존하고_분류는_독립_값으로_검증한다() {
        assertThat(AdminQuestionRules.hint("  힌트\n")).isEqualTo("  힌트\n");
        assertThat(AdminQuestionRules.hint(" \uFEFF")).isNull();
        assertThatCode(() -> AdminQuestionRules.requireCategory(AdminQuestionRules.Major.PERSONALITY, null)).doesNotThrowAnyException();
        assertThatThrownBy(() -> AdminQuestionRules.requireCategory(AdminQuestionRules.Major.CS, null))
                .isInstanceOfSatisfying(AdminQuestionRules.RuleViolation.class,
                        e -> assertThat(e.kind()).isEqualTo(AdminQuestionRules.Kind.ADMIN_INVALID_CATEGORY));
    }

    @Test
    void 신고_선택과_버전_충돌은_서로_다른_업무_오류다() {
        assertThat(AdminQuestionRules.reportIds(3L, List.of(3L, 1L, 3L))).containsExactly(1L, 3L);
        assertThatThrownBy(() -> AdminQuestionRules.reportIds(2L, List.of(1L)))
                .isInstanceOfSatisfying(AdminQuestionRules.RuleViolation.class,
                        e -> assertThat(e.kind()).isEqualTo(AdminQuestionRules.Kind.ADMIN_INVALID_REPORT_SELECTION));
        assertThatThrownBy(() -> AdminQuestionRules.requireRevision(1, 0L))
                .isInstanceOfSatisfying(AdminQuestionRules.RuleViolation.class,
                        e -> assertThat(e.kind()).isEqualTo(AdminQuestionRules.Kind.ADMIN_REVISION_CONFLICT));
    }
}
