package com.likelion.answerfit.mypage.domain.model;

import java.time.Instant;
import java.util.List;

public final class MyPageData {
    private MyPageData() {}

    public record Section(String type, int count, Long score) {}

    public record InterviewRecord(
            String id,
            String title,
            String type,
            List<Section> sections,
            String mode,
            int count,
            long score,
            String groupId,
            String groupName,
            Instant startedAt,
            String deleteAfter) {}

    public record ArchiveQuestion(
            String id,
            String kind,
            String category,
            String text,
            long likes,
            boolean liked,
            boolean mine,
            String status,
            boolean reported,
            String createdOn,
            String approvedOn,
            String answer,
            String categoryId,
            String reviewedOn) {}

    public record LikedAnswer(
            String id,
            String interviewId,
            String text,
            String date,
            String typeLabel,
            Long score) {}
}
