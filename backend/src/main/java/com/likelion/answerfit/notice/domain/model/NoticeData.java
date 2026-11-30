package com.likelion.answerfit.notice.domain.model;

import java.time.Instant;
import java.util.List;

public record NoticeData(Long id, String title, String content, Instant createdAt, long views) {
    public record Comment(Long id, Long authorId, String content, Instant createdAt) {}
    public record Page(List<NoticeData> items, int page, int pages) {}
}
