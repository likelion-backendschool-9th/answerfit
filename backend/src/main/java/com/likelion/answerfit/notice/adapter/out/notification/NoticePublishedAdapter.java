package com.likelion.answerfit.notice.adapter.out.notification;

import java.time.Instant;

import org.springframework.stereotype.Component;

import com.likelion.answerfit.notice.application.port.out.NoticePublished;
import com.likelion.answerfit.notification.application.port.in.NotificationEvent;
import com.likelion.answerfit.notification.application.port.in.PublishNotificationEvent;

@Component
public final class NoticePublishedAdapter implements NoticePublished {
    private final PublishNotificationEvent events;

    public NoticePublishedAdapter(PublishNotificationEvent events) {
        this.events = events;
    }

    @Override
    public void publish(long id, Instant occurredAt) {
        events.append(() -> NotificationEvent.notice(id, occurredAt));
    }
}
