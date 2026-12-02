package com.likelion.answerfit.learning;

import com.likelion.answerfit.learning.domain.model.Learning;
import com.likelion.answerfit.learning.domain.model.Learning.Attempt;
import java.time.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class LearningTest {
    @Test
    void 빈_데이터는_0일과_빈_분야다() {
        var result = Learning.summarize(List.of(), List.of(), LocalDate.of(2026, 12, 1));
        assertThat(result.streakDays()).isZero();
        assertThat(result.categories().values()).allMatch(List::isEmpty);
    }

    @Test
    void 한국_월경계와_이전기간_평균을_계산한다() {
        var result = Learning.summarize(List.of(
            new Attempt("DB", 80, Instant.parse("2026-11-30T15:00:00Z")),
            new Attempt("DB", 91, Instant.parse("2026-12-01T00:00:00Z")),
            new Attempt("DB", 50, Instant.parse("2026-11-30T14:59:59Z")),
            new Attempt("OS", 60, Instant.parse("2026-09-30T15:00:00Z"))), List.of(), LocalDate.of(2026, 12, 1));
        assertThat(result.categories().get("month")).containsExactly(new Learning.CategoryScore("DB", 86, 50L, 2));
        assertThat(result.categories().get("quarter")).hasSize(2);
        assertThat(result.categories().get("all")).allMatch(score -> score.previous() == null);
    }

    @Test
    void 같은날은_한번만_세고_어제부터도_연속학습을_유지한다() {
        var completed = List.of(Instant.parse("2026-11-30T10:00:00Z"), Instant.parse("2026-11-30T11:00:00Z"), Instant.parse("2026-11-29T10:00:00Z"));
        assertThat(Learning.summarize(List.of(), completed, LocalDate.of(2026, 12, 1)).streakDays()).isEqualTo(2);
        assertThat(Learning.summarize(List.of(), completed, LocalDate.of(2026, 12, 2)).streakDays()).isZero();
    }
}
