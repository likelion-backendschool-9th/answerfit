package com.likelion.answerfit.interview.adapter.in.scheduling;

import java.time.Clock;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;

import com.likelion.answerfit.interview.adapter.out.notification.PostgresVideoReminderQueue;
import com.likelion.answerfit.interview.application.service.ScheduleVideoReminders;
import com.likelion.answerfit.notification.application.port.in.PublishNotificationEvent;

@Component
@ConditionalOnProperty(name = "answerfit.notification.enabled", havingValue = "true")
public final class VideoReminderWorker {
    private final ScheduleVideoReminders reminders;

    public VideoReminderWorker(NamedParameterJdbcTemplate jdbc, PlatformTransactionManager transactions,
            PublishNotificationEvent events) {
        this.reminders = new ScheduleVideoReminders(new PostgresVideoReminderQueue(jdbc, transactions, events), Clock.systemUTC());
    }

    @Scheduled(fixedDelayString = "${answerfit.notification.video-reminder-delay-ms:60000}")
    public void enqueueDue() {
        reminders.run();
    }
}
