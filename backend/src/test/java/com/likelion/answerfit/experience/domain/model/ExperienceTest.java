package com.likelion.answerfit.experience.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.likelion.answerfit.experience.domain.exception.InvalidExperienceException;
import com.likelion.answerfit.experience.domain.model.Experience.Profile;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class ExperienceTest {

    private static final LocalDate MARCH_4 = LocalDate.of(2025, 3, 4);

    private static Profile profile(String title, LocalDate startedOn, LocalDate endedOn) {
        return new Profile(title, ActivityType.CONTEST, startedOn, endedOn, " 학교 ", null);
    }

    private static ExperienceDetail newDetail(String... keywords) {
        return ExperienceDetail.of(null, List.of(keywords), "내용", "성과");
    }

    private static Experience saved() {
        return Experience.restore(1L, 7L, profile("공모전", null, null), List.of(
                ExperienceDetail.restore(10L, List.of("협업"), "역할 분담", "장려상"),
                ExperienceDetail.restore(11L, List.of("분석력"), "회귀 분석", "")));
    }

    @Test
    void 만들_때_글을_다듬는다() {
        Experience experience = Experience.create(7L, profile(" 공모전 ", MARCH_4, MARCH_4), List.of(newDetail("협업", " 협업 ", "", "분석력")));

        assertThat(experience.getProfile().title()).isEqualTo("공모전");
        assertThat(experience.getProfile().organization()).isEqualTo("학교");
        assertThat(experience.getProfile().role()).isEmpty();
        assertThat(experience.getDetails().get(0).getKeywords()).containsExactly("협업", "분석력");
        assertThat(experience.isOwnedBy(7L)).isTrue();
        assertThat(experience.isOwnedBy(8L)).isFalse();
    }

    @Test
    void 제목은_공백_제외_1자부터_100자까지다() {
        assertThatThrownBy(() -> Experience.create(7L, profile("  ", null, null), List.of(newDetail())))
                .isInstanceOf(InvalidExperienceException.class);
        assertThatThrownBy(() -> Experience.create(7L, profile("가".repeat(101), null, null), List.of(newDetail())))
                .isInstanceOf(InvalidExperienceException.class);
        assertThat(Experience.create(7L, profile("가".repeat(100), null, null), List.of(newDetail())).getProfile().title()).hasSize(100);
    }

    @Test
    void 종료일은_시작일과_같은_날까지_되고_앞서거나_혼자_있으면_막는다() {
        assertThatThrownBy(() -> Experience.create(7L, profile("A", MARCH_4, MARCH_4.minusDays(1)), List.of(newDetail())))
                .isInstanceOf(InvalidExperienceException.class);
        assertThatThrownBy(() -> Experience.create(7L, profile("A", null, MARCH_4), List.of(newDetail())))
                .isInstanceOf(InvalidExperienceException.class);
    }

    @Test
    void 역량_행은_1개부터_20개까지이고_새_경험에는_ID를_보낼_수_없다() {
        assertThatThrownBy(() -> Experience.create(7L, profile("A", null, null), List.of()))
                .isInstanceOf(InvalidExperienceException.class);
        assertThatThrownBy(() -> Experience.create(7L, profile("A", null, null), Collections.nCopies(21, newDetail())))
                .isInstanceOf(InvalidExperienceException.class);
        assertThatThrownBy(() -> Experience.create(7L, profile("A", null, null), List.of(ExperienceDetail.of(10L, List.of(), "", ""))))
                .isInstanceOf(InvalidExperienceException.class);
    }

    @Test
    void 키워드는_20개_키워드마다_20자까지_글은_5000자까지다() {
        List<String> many = java.util.stream.IntStream.range(0, 21).mapToObj(i -> "키워드" + i).toList();
        assertThatThrownBy(() -> newDetail(many.toArray(String[]::new))).isInstanceOf(InvalidExperienceException.class);
        assertThatThrownBy(() -> newDetail("가".repeat(21))).isInstanceOf(InvalidExperienceException.class);
        assertThatThrownBy(() -> ExperienceDetail.of(null, List.of(), "가".repeat(5001), "")).isInstanceOf(InvalidExperienceException.class);
        assertThat(ExperienceDetail.of(null, List.of(), "가".repeat(5000), null).getPerformance()).isEmpty();
    }

    @Test
    void 고치면_ID가_있는_행은_고치고_없는_행은_더하고_빠진_행은_지운다() {
        Experience experience = saved();

        experience.update(profile("공모전 본선", MARCH_4, null), List.of(
                ExperienceDetail.of(11L, List.of("분석력", "협업"), "회귀 분석", "최우수상"),
                newDetail("리더십")));

        assertThat(experience.getProfile().title()).isEqualTo("공모전 본선");
        assertThat(experience.getDetails()).extracting(ExperienceDetail::getId).containsExactly(11L, null);
        assertThat(experience.getDetails().get(0).getKeywords()).containsExactly("분석력", "협업");
        assertThat(experience.getDetails().get(0).getPerformance()).isEqualTo("최우수상");
    }

    @Test
    void 이_경험의_것이_아니거나_겹친_역량_행_ID가_있으면_아무것도_바꾸지_않는다() {
        Experience experience = saved();

        assertThatThrownBy(() -> experience.update(profile("바뀐 제목", null, null), List.of(ExperienceDetail.of(10L, List.of(), "바뀐 내용", ""), ExperienceDetail.of(99L, List.of(), "", ""))))
                .isInstanceOf(InvalidExperienceException.class);
        assertThatThrownBy(() -> experience.update(profile("바뀐 제목", null, null), List.of(ExperienceDetail.of(10L, List.of(), "", ""), ExperienceDetail.of(10L, List.of(), "", ""))))
                .isInstanceOf(InvalidExperienceException.class);

        assertThat(experience.getProfile().title()).isEqualTo("공모전");
        assertThat(experience.getDetails()).extracting(ExperienceDetail::getContent).containsExactly("역할 분담", "회귀 분석");
    }
}
