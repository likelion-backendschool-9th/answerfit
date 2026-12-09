package com.likelion.answerfit.notification.domain;

import java.time.Instant;

public record Notification(long id, Kind kind, String content, long targetId, Instant occurredAt, Instant readAt) {
    public enum Kind {
        NOTICE_PUBLISHED, QUESTION_APPROVED, QUESTION_REJECTED,
        REPORT_DISMISSED, REPORT_QUESTION_HIDDEN, REPORT_QUESTION_DELETED,
        VIDEO_EXPIRING, VIDEO_DELETED, ANALYSIS_COMPLETED, AI_QUOTA_EXHAUSTED,
        ERROR_LOGGED, ADMIN_MESSAGE
    }
}
