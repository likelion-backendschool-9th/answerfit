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

/** PT 회차에 보여 준 기사 후보. 원문은 저장하지 않고 제목·요약·원문 링크만 둔다(pt.json _article_policy). */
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

    @Column(name = "url", nullable = false, length = 1000)
    private String url;

    @Column(name = "published_at", nullable = false)
    private Instant publishedAt;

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
}
