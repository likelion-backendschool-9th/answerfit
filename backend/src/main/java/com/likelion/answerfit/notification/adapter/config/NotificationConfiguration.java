package com.likelion.answerfit.notification.adapter.config;

import java.time.Clock;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import com.likelion.answerfit.notification.adapter.in.event.NotificationOutboxWorker;
import com.likelion.answerfit.notification.adapter.in.web.NotificationStreams;
import com.likelion.answerfit.notification.adapter.out.persistence.PostgresNotificationInbox;
import com.likelion.answerfit.notification.adapter.out.persistence.PostgresNotificationOutbox;
import com.likelion.answerfit.notification.application.port.in.PublishNotificationEvent;
import com.likelion.answerfit.notification.application.port.out.VideoReminderGuard;
import com.likelion.answerfit.notification.application.service.NotificationService;

@Configuration(proxyBeanMethods = false)
class NotificationConfiguration {
    @Bean
    @ConditionalOnProperty(name = "answerfit.notification.enabled", havingValue = "false", matchIfMissing = true)
    PublishNotificationEvent disabledNotificationPublisher() {
        return event -> {};
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "answerfit.notification.enabled", havingValue = "true")
    static class Enabled {
        @Bean
        Clock notificationClock() {
            return Clock.systemUTC();
        }

        @Bean
        PostgresNotificationInbox notificationInbox(NamedParameterJdbcTemplate jdbc, PlatformTransactionManager transactions) {
            return new PostgresNotificationInbox(jdbc, transactions);
        }

        @Bean
        PostgresNotificationOutbox notificationOutbox(NamedParameterJdbcTemplate jdbc) {
            return new PostgresNotificationOutbox(jdbc);
        }

        @Bean
        NotificationService notificationService(PostgresNotificationInbox inbox, VideoReminderGuard videoReminders,
                @Qualifier("notificationClock") Clock clock) {
            return new NotificationService(inbox, inbox, videoReminders, clock);
        }

        @Bean
        NotificationOutboxWorker notificationOutboxWorker(PostgresNotificationOutbox outbox, PostgresNotificationInbox inbox,
                NotificationService service, @Qualifier("notificationClock") Clock clock) {
            return new NotificationOutboxWorker(outbox, inbox, service, clock);
        }

        @Bean
        NotificationStreams notificationStreams(NotificationService service, @Qualifier("notificationClock") Clock clock) {
            return new NotificationStreams(service, clock);
        }
    }
}
