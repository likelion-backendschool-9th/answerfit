package com.likelion.answerfit.notification.application.port.in;

@FunctionalInterface
public interface RecordNotification {
    void record(NotificationEvent event);
}
