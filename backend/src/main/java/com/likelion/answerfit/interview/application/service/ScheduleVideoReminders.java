package com.likelion.answerfit.interview.application.service;

import java.time.Clock;
import java.time.Duration;

import com.likelion.answerfit.interview.application.port.out.VideoReminderQueue;

public final class ScheduleVideoReminders {
    private final VideoReminderQueue queue;
    private final Clock clock;

    public ScheduleVideoReminders(VideoReminderQueue queue, Clock clock) {
        this.queue = queue;
        this.clock = clock;
    }

    public void run() {
        var now = clock.instant();
        queue.enqueueDue(now, now.plus(Duration.ofHours(72)));
    }
}
