package com.likelion.answerfit.interview.entity;

import java.time.Instant;

import org.springframework.util.Assert;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * PT 회차에 보여 준 과제 후보. 사기업은 기사로, 원문은 저장하지 않고 제목·요약·원문 링크만 둔다(pt.json _article_policy).
 * 공기업은 NCS 발표과제로, 제목·지시문(summary)·직무(press)·배경자료·과제 ID를 두고 링크와 날짜는 비운다.
 */
@Entity
@Table(name = "interview_pt_articles", indexes = @Index(name = "idx_interview_pt_articles_session", columnList = "session_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InterviewPtArticle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "session_id", nullable = false)
    private Long sessionId;

    @Column(name = "seq", nullable = false)
    private short seq;

    @Column(name = "title", nullable = false, length = 300)
    private String title;

    @Column(name = "summary", nullable = false, columnDefinition = "text")
    private String summary;

    @Column(name = "press", nullable = false, length = 100)
    private String press;

    @Column(name = "url", length = 1000)
    private String url;

    @Column(name = "published_at")
    private Instant publishedAt;

    /** 공기업 발표과제 ID(pt_tasks.json). 사기업 기사는 null이다. */
    @Column(name = "task_id", length = 30)
    private String taskId;

    @Column(name = "background", columnDefinition = "text")
    private String background;

    /** 메모에 꼭 적어야 하는 산출물(none·code·diagram) */
    @Column(name = "artifact", length = 20)
    private String artifact;

    public InterviewPtArticle(long sessionId, short seq, String title, String summary, String press, String url,
            Instant publishedAt) {
        Assert.hasText(title, "기사 제목은 필수입니다.");
        Assert.hasText(url, "기사 링크는 필수입니다.");
        this.sessionId = sessionId;
        this.seq = seq;
        this.title = title.length() > 300 ? title.substring(0, 300) : title;
        this.summary = summary == null ? "" : summary;
        this.press = press.length() > 100 ? press.substring(0, 100) : press;
        this.url = url;
        this.publishedAt = publishedAt;
    }

    public static InterviewPtArticle task(long sessionId, short seq, String taskId, String title, String instruction,
            String track, String background, String artifact) {
        Assert.hasText(taskId, "과제 ID는 필수입니다.");
        Assert.hasText(title, "과제 제목은 필수입니다.");
        var task = new InterviewPtArticle();
        task.sessionId = sessionId;
        task.seq = seq;
        task.title = title.length() > 300 ? title.substring(0, 300) : title;
        task.summary = instruction == null ? "" : instruction;
        task.press = track == null ? "" : track.length() > 100 ? track.substring(0, 100) : track;
        task.taskId = taskId;
        task.background = background == null ? "" : background;
        task.artifact = artifact == null ? "none" : artifact;
        return task;
    }
}
