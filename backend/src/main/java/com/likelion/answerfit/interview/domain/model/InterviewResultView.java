package com.likelion.answerfit.interview.domain.model;

import java.time.Instant;
import java.util.List;

public record InterviewResultView(String state, Result result) {
    public record Progress(int percent, int total) {}

    public record Result(
            String id,
            String title,
            String company,
            String mode,
            String type,
            String groupId,
            String groupName,
            Instant startedAt,
            String deleteAfter,
            List<Item> items) {}

    public record KeywordCheck(String keyword, boolean said) {}

    public record Item(
            String id,
            String label,
            String parentId,
            String category,
            String title,
            String text,
            Integer score,
            Integer accuracy,
            String accuracyNote,
            Integer gaze,
            String gazeNote,
            Integer seconds,
            String comment,
            List<KeywordCheck> keywordChecks,
            List<String> keywords,
            String tip,
            String transcript,
            boolean videoAvailable) {}
}
