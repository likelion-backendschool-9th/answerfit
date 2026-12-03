package com.likelion.answerfit.evaluation.entity;

import java.time.Instant;
import org.hibernate.annotations.CreationTimestamp;
import org.springframework.util.Assert;
import com.likelion.answerfit.interview.entity.InterviewQuestion;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 경험 면접 메인 질문의 경험 적합도(#140). 점수에는 넣지 않는다.
 * 사용 경험을 답변에서 확인하지 못하면 usedExperienceId와 fitLevel이 null이다. 경험을 지우면 ID가 null이 된다.
 */
@Entity
@Table(name = "answer_experience_fits")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AnswerExperienceFit {

    @Id
    private Long questionId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "question_id")
    private InterviewQuestion question;

    @Column(name = "used_experience_id")
    private Long usedExperienceId;

    /** GOOD, FAIR, POOR */
    @Column(name = "fit_level", length = 10)
    private String fitLevel;

    @Column(name = "recommended_experience_id")
    private Long recommendedExperienceId;

    @Column(name = "fit_comment", columnDefinition = "text")
    private String fitComment;

    @Column(name = "mismatch_comment", columnDefinition = "text")
    private String mismatchComment;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public AnswerExperienceFit(InterviewQuestion question) {
        Assert.notNull(question, "질문은 필수입니다.");
        this.question = question;
    }

    /** 다시 분석하면 마지막 판정으로 덮어쓴다. 추천이 사용 경험과 같으면 추천을 지운다. */
    public void record(Long usedExperienceId, String fitLevel, Long recommendedExperienceId, String fitComment,
            String mismatchComment) {
        this.usedExperienceId = usedExperienceId;
        this.fitLevel = usedExperienceId == null ? null : fitLevel;
        this.recommendedExperienceId = recommendedExperienceId != null && recommendedExperienceId.equals(usedExperienceId)
                ? null : recommendedExperienceId;
        this.fitComment = fitComment;
        this.mismatchComment = usedExperienceId == null ? null : mismatchComment;
    }
}
