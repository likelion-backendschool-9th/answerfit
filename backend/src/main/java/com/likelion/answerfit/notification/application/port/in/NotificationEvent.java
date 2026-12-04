package com.likelion.answerfit.notification.application.port.in;

import com.likelion.answerfit.notification.domain.Notification.Kind;

import java.time.Instant;
import java.util.Objects;

/** An already determined source transition. Recipient is null only for a shared notice. */
public record NotificationEvent(String eventId, Kind kind, Long recipientId, long targetId,
        Instant occurredAt, Instant videoExpiresAt) {

    public NotificationEvent {
        Objects.requireNonNull(kind);
        Objects.requireNonNull(occurredAt);
        if (eventId == null || eventId.isBlank() || eventId.length() > 180 || targetId <= 0
                || (recipientId == null ? kind != Kind.NOTICE_PUBLISHED && kind != Kind.ADMIN_MESSAGE
                        : kind == Kind.NOTICE_PUBLISHED || recipientId <= 0)) {
            throw new IllegalArgumentException("Invalid notification event identity or recipient");
        }
        if (kind == Kind.VIDEO_EXPIRING && (videoExpiresAt == null || !videoExpiresAt.isAfter(occurredAt))) {
            throw new IllegalArgumentException("Invalid video expiry reminder");
        }
    }

    public static NotificationEvent personal(Kind kind, long targetId, long transitionId, long recipientId, Instant at) {
        return new NotificationEvent(kind + ":" + targetId + ":" + transitionId, kind, recipientId, targetId, at, null);
    }

    public static NotificationEvent notice(long noticeId, Instant at) {
        return new NotificationEvent("NOTICE_PUBLISHED:" + noticeId, Kind.NOTICE_PUBLISHED, null, noticeId, at, null);
    }
}
