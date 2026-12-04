package com.likelion.answerfit.interview.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;

class InterviewPtTest {

    private static final Instant SHOWN = Instant.parse("2026-12-04T00:00:00Z");

    @Test
    void 준비_마감은_후보를_보여_준_때부터_20분이다() {
        assertThat(new InterviewPt(1, SHOWN).getPrepEndsAt()).isEqualTo(Instant.parse("2026-12-04T00:20:00Z"));
    }

    @Test
    void 기사를_고르기_전에는_발표를_시작할_수_없다() {
        var pt = new InterviewPt(1, SHOWN);

        assertThatThrownBy(() -> pt.startPresentation(SHOWN.plusSeconds(60))).isInstanceOf(IllegalStateException.class);
        assertThat(pt.getPhase()).isEqualTo(PtPhase.PREPARING);
    }

    @Test
    void 마감_전에_고르면_준비가_이어지고_발표는_6분이며_다시_시작해도_처음_시각을_유지한다() {
        var pt = new InterviewPt(1, SHOWN);
        pt.select(10, SHOWN.plusSeconds(180));
        assertThat(pt.getPhase()).isEqualTo(PtPhase.PREPARING);

        pt.startPresentation(SHOWN.plusSeconds(600));
        pt.startPresentation(SHOWN.plusSeconds(700));

        assertThat(pt.getPresentationEndsAt()).isEqualTo(SHOWN.plusSeconds(600 + 360));
    }

    @Test
    void 마감이_지난_뒤에_고르면_고른_때부터_발표가_시작된다() {
        var pt = new InterviewPt(1, SHOWN);
        Instant late = SHOWN.plusSeconds(20 * 60 + 30);

        pt.select(10, late);

        assertThat(pt.getPhase()).isEqualTo(PtPhase.PRESENTING);
        assertThat(pt.getPresentationStartedAt()).isEqualTo(late);
    }

    @Test
    void 기사는_한_번만_고른다() {
        var pt = new InterviewPt(1, SHOWN);
        pt.select(10, SHOWN);

        assertThatThrownBy(() -> pt.select(11, SHOWN)).isInstanceOf(IllegalStateException.class);
        assertThat(pt.getSelectedArticleId()).isEqualTo(10);
    }

    @Test
    void 메모는_발표가_끝나기_전까지만_고친다() {
        var pt = new InterviewPt(1, SHOWN);
        pt.writeMemo("도입 배경");
        pt.select(10, SHOWN);
        pt.startPresentation(SHOWN);
        pt.writeMemo("결론");

        assertThat(pt.getMemo()).isEqualTo("결론");
    }
}
