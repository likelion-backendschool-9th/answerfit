package com.likelion.answerfit.notification.application.port.in;

import java.time.Instant;
import java.util.List;

import com.likelion.answerfit.notification.domain.Notification;

public interface NotificationInboxUseCase {
    Page list(long memberId, Cursor cursor, int limit);
    ReadResult read(long memberId, long notificationId);

    record Cursor(Instant occurredAt, long id) {}
    record Page(List<Notification> items, long unreadCount, Cursor nextCursor) {}
    record ReadResult(long id, Instant readAt, long unreadCount) {}

    enum Failure { FORBIDDEN, NOT_FOUND, INVALID_INPUT }

    final class Rejected extends RuntimeException {
        private final Failure failure;

        public Rejected(Failure failure) {
            this.failure = failure;
        }

        public Failure failure() {
            return failure;
        }
    }
}
