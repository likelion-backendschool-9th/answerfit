package com.likelion.answerfit.question.admin.adapter.out.generation;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** 작업 실행기는 행을 조건부 갱신한다. 이 매핑으로 로컬 Hibernate 스키마도 같은 필드를 갖는다. */
@Entity
@Table(name = "question_answer_jobs",
        uniqueConstraints = @UniqueConstraint(name = "uk_question_answer_jobs_input", columnNames = {"question_id", "input_revision"}),
        indexes = @Index(name = "idx_question_answer_jobs_ready", columnList = "status,available_at"))
public class QuestionAnswerJob {
    @Id
    @Column(length = 36)
    private String id;
    @Column(name = "question_id", nullable = false)
    private long questionId;
    @Column(name = "input_revision", nullable = false)
    private long inputRevision;
    @Column(nullable = false, length = 20)
    private String major;
    @Column(name = "category_id")
    private Long categoryId;
    @Column(nullable = false, columnDefinition = "text")
    private String content;
    @Column(columnDefinition = "text")
    private String hint;
    @Column(nullable = false, length = 20)
    private String status;
    @Column(nullable = false)
    private int attempts;
    @Column(name = "available_at", nullable = false)
    private Instant availableAt;
    @Column(name = "lease_token", length = 36)
    private String leaseToken;

    protected QuestionAnswerJob() {}
}
