package com.likelion.answerfit.notification.application.port.in;

import java.util.function.Supplier;

@FunctionalInterface
public interface PublishNotificationEvent {
    /** The enabled adapter appends within the source domain's open transaction. */
    void append(Supplier<NotificationEvent> event);
}
