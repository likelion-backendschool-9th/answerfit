package com.likelion.answerfit.interview.entity;

import java.time.Duration;
import java.time.Instant;

import org.springframework.util.Assert;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * PT 회차의 진행 상태. 키는 회차 ID다. 시각은 서버가 정하고 화면은 마감 시각으로 남은 시간을 그린다.
 * 상태가 맞지 않는 요청은 IllegalStateException이고 저장소가 409로 바꾼다.
 */
@Entity
@Table(name = "interview_pt")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InterviewPt {

    public static final Duration PREPARATION = Duration.ofMinutes(20);
    public static final Duration PRESENTATION = Duration.ofMinutes(6);
    public static final int MAX_MEMO_LENGTH = 5_000;
    /** 발표는 회차의 첫 문항으로 둔다. 녹화 업로드·글자 변환·영상 보관을 다른 답변과 같이 쓴다. */
    public static final String PRESENTATION_INTENT = "PT_PRESENTATION";
    public static final String PRESENTATION_TEXT = "고른 기사의 기술이나 사건을 분석하고, 우리 서비스에 어떻게 적용하거나 대비할지 발표해 주세요.";
    /** 공기업은 기사가 아니라 NCS 발표과제를 고른다 */
    public static final String PUBLIC_PRESENTATION_TEXT = "고른 과제의 지시문과 배경자료를 바탕으로 발표해 주세요.";

    public static String presentationText(CompanyType companyType) {
        return companyType == CompanyType.PUBLIC ? PUBLIC_PRESENTATION_TEXT : PRESENTATION_TEXT;
    }

    @Id
    @Column(name = "session_id")
    private Long sessionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "phase", nullable = false, length = 20)
    private PtPhase phase;

    @Column(name = "prep_ends_at", nullable = false)
    private Instant prepEndsAt;

    @Column(name = "selected_article_id")
    private Long selectedArticleId;

    @Column(name = "memo", columnDefinition = "text")
    private String memo;

    @Column(name = "presentation_started_at")
    private Instant presentationStartedAt;

    @Column(name = "presentation_ends_at")
    private Instant presentationEndsAt;

    public InterviewPt(long sessionId, Instant shownAt) {
        this.sessionId = sessionId;
        this.phase = PtPhase.PREPARING;
        this.prepEndsAt = shownAt.plus(PREPARATION);
    }

    /** 한 번만 고른다. 준비 마감이 지난 뒤에 고르면 바로 발표가 시작된다. */
    public void select(long articleId, Instant now) {
        if (phase != PtPhase.PREPARING || selectedArticleId != null) throw new IllegalStateException("기사는 한 번만 고를 수 있어요.");
        this.selectedArticleId = articleId;
        if (!now.isBefore(prepEndsAt)) startPresentation(now);
    }

    /** 기사를 고른 뒤에만 시작한다. 이미 발표 중이면 처음 시각을 그대로 둔다. */
    public void startPresentation(Instant now) {
        if (phase == PtPhase.PRESENTING) return;
        if (phase != PtPhase.PREPARING) throw new IllegalStateException("발표를 시작할 수 없는 단계예요.");
        if (selectedArticleId == null) throw new IllegalStateException("기사를 먼저 골라 주세요.");
        this.phase = PtPhase.PRESENTING;
        this.presentationStartedAt = now;
        this.presentationEndsAt = now.plus(PRESENTATION);
    }

    /** 발표 질문을 만든 뒤 질의응답을 연다. 이미 열었으면 그대로 둔다. */
    public void openQna() {
        if (phase == PtPhase.QNA) return;
        if (phase != PtPhase.PRESENTING) throw new IllegalStateException("발표가 끝나야 질의응답을 시작할 수 있어요.");
        this.phase = PtPhase.QNA;
    }

    /** 준비·발표 중에만 고친다. */
    public void writeMemo(String memo) {
        Assert.isTrue(memo == null || memo.length() <= MAX_MEMO_LENGTH, "메모가 너무 길어요.");
        if (phase != PtPhase.PREPARING && phase != PtPhase.PRESENTING) throw new IllegalStateException("메모는 발표가 끝나기 전까지만 고칠 수 있어요.");
        this.memo = memo;
    }
}
