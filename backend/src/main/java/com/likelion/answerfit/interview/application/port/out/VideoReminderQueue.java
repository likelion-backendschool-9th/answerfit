package com.likelion.answerfit.interview.application.port.out;

import java.time.Instant;

@FunctionalInterface
public interface VideoReminderQueue {
    void enqueueDue(Instant now, Instant through);
}
