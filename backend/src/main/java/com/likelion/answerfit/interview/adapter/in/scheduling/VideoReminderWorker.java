package com.likelion.answerfit.interview.adapter.in.scheduling;

import java.time.Clock;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.interview.application.port.out.VideoReminderQueue;
import com.likelion.answerfit.interview.application.service.ScheduleVideoReminders;

@Component
@ConditionalOnProperty(name = "answerfit.notification.enabled", havingValue = "true")
public final class VideoReminderWorker {
    private final ScheduleVideoReminders reminders;

    public VideoReminderWorker(VideoReminderQueue queue) {
        this.reminders = new ScheduleVideoReminders(queue, Clock.systemUTC());
    }

    @Scheduled(fixedDelayString = "${answerfit.notification.video-reminder-delay-ms:60000}")
    public void enqueueDue() {
        reminders.run();
    }
}
