package com.likelion.answerfit.notification.application.port.out;

import java.time.Instant;

@FunctionalInterface
public interface VideoReminderGuard {
    /** Runs the save in the transaction that verifies and locks the matching video session. */
    void whenCurrent(long sessionId, long memberId, Instant expectedExpiry, Runnable save);
}
