package com.likelion.answerfit.question.admin.adapter.out.notification;

import java.time.Instant;

import org.springframework.stereotype.Component;

import com.likelion.answerfit.notification.application.port.in.NotificationEvent;
import com.likelion.answerfit.notification.application.port.in.PublishNotificationEvent;
import com.likelion.answerfit.notification.domain.Notification.Kind;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionCommands.Status;
import com.likelion.answerfit.question.admin.application.port.in.AdminReportAction;
import com.likelion.answerfit.question.admin.application.port.out.AdminModerationNotifications;

@Component
public final class AdminModerationNotificationAdapter implements AdminModerationNotifications {
    private final PublishNotificationEvent events;

    public AdminModerationNotificationAdapter(PublishNotificationEvent events) {
        this.events = events;
    }

    @Override
    public void questionReviewed(long questionId, long revision, long authorId, Status status) {
        Kind kind = switch (status) {
            case APPROVED -> Kind.QUESTION_APPROVED;
            case REJECTED -> Kind.QUESTION_REJECTED;
            default -> throw new IllegalArgumentException("Expected a finalized question review");
        };
        events.append(() -> NotificationEvent.personal(kind, questionId, revision, authorId, Instant.now()));
    }

    @Override
    public void reportHandled(long reportId, long moderationId, long reporterId, AdminReportAction action) {
        Kind kind = switch (action) {
            case DISMISS -> Kind.REPORT_DISMISSED;
            case HIDE -> Kind.REPORT_QUESTION_HIDDEN;
            case DELETE -> Kind.REPORT_QUESTION_DELETED;
        };
        events.append(() -> NotificationEvent.personal(kind, reportId, moderationId, reporterId, Instant.now()));
    }
}
