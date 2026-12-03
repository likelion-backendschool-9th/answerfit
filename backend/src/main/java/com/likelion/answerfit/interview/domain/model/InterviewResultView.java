package com.likelion.answerfit.interview.domain.model;

import java.time.Instant;
import java.util.List;

public record InterviewResultView(String state, Result result) {
    /** failed는 자동 재시도 뒤에도 분석에 실패해 다시 분석을 요청해야 하는 상태다(#118). */
    public record Progress(int percent, int total, boolean failed) {}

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
            Integer score,
            List<Section> sections,
            List<Item> items) {}

    /** 묶은 면접의 섹션. 진행 순서대로이며 score는 섹션 점수다(없으면 null). */
    public record Section(String type, int count, Integer score) {}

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
            boolean videoAvailable,
            String type) {}
}
