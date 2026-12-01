package com.likelion.answerfit.notification.adapter.in.event;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

import com.likelion.answerfit.notification.adapter.out.persistence.PostgresNotificationInbox;
import com.likelion.answerfit.notification.adapter.out.persistence.PostgresNotificationOutbox;
import com.likelion.answerfit.notification.application.port.in.RecordNotification;
import com.likelion.answerfit.notification.application.service.NotificationService;

public final class NotificationOutboxWorker {
    private static final int MAX_ATTEMPTS = 8;
    private static final Logger log = LoggerFactory.getLogger(NotificationOutboxWorker.class);

    private final PostgresNotificationOutbox outbox;
    private final PostgresNotificationInbox inbox;
    private final RecordNotification record;
    private final Clock clock;

    public NotificationOutboxWorker(PostgresNotificationOutbox outbox, PostgresNotificationInbox inbox,
            RecordNotification record, Clock clock) {
        this.outbox = outbox;
        this.inbox = inbox;
        this.record = record;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${answerfit.notification.outbox-delay-ms:1000}")
    public void process() {
        for (int count = 0; count < 50; count++) {
            var next = outbox.claim();
            if (next.isEmpty()) return;
            var claim = next.get();
            try {
                record.record(claim.event());
            } catch (RuntimeException failure) {
                boolean terminal = failure instanceof IllegalArgumentException || claim.attempts() >= MAX_ATTEMPTS;
                log.warn("Notification outbox entry {} failed at attempt {} (terminal={})",
                        claim.id(), claim.attempts(), terminal, failure);
                outbox.finish(claim, false, terminal, failure.getClass().getSimpleName());
                continue;
            }
            outbox.finish(claim, true, false, null);
        }
    }

    @Scheduled(fixedDelayString = "${answerfit.notification.cleanup-delay-ms:60000}")
    public void purge() {
        var now = clock.instant();
        inbox.purge(now);
        outbox.purge(now.minus(NotificationService.RETENTION));
    }
}
