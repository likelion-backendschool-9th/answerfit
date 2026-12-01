package com.likelion.answerfit.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.support.TransactionTemplate;

import com.likelion.answerfit.interview.adapter.out.notification.PostgresVideoReminderQueue;
import com.likelion.answerfit.notification.adapter.in.event.NotificationOutboxWorker;
import com.likelion.answerfit.notification.adapter.out.persistence.PostgresNotificationInbox;
import com.likelion.answerfit.notification.adapter.out.persistence.PostgresNotificationOutbox;
import com.likelion.answerfit.notification.application.port.in.NotificationEvent;
import com.likelion.answerfit.notification.application.port.in.NotificationInboxUseCase.Failure;
import com.likelion.answerfit.notification.application.port.in.NotificationInboxUseCase.Rejected;
import com.likelion.answerfit.notification.application.port.in.WatchNotificationInbox.Version;
import com.likelion.answerfit.notification.application.service.NotificationService;
import com.likelion.answerfit.notification.domain.Notification.Kind;

@EnabledIfEnvironmentVariable(named = "ANSWERFIT_NOTIFICATION_TEST_PG_URL", matches = "jdbc:postgresql:.*")
class NotificationPostgresTest {
    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private JdbcTemplate admin;
    private JdbcTemplate sql;
    private String schema;
    private TransactionTemplate transaction;
    private PostgresNotificationInbox inbox;
    private PostgresNotificationOutbox outbox;
    private NotificationService service;
    private NotificationOutboxWorker worker;
    private PostgresVideoReminderQueue reminders;

    @BeforeEach
    void setUp() {
        String url = System.getenv("ANSWERFIT_NOTIFICATION_TEST_PG_URL");
        schema = "notification_test_" + UUID.randomUUID().toString().replace("-", "");
        var root = new DriverManagerDataSource(url);
        admin = new JdbcTemplate(root);
        admin.execute("create schema " + schema);
        var dataSource = new DriverManagerDataSource(url + (url.contains("?") ? "&" : "?") + "currentSchema=" + schema);
        sql = new JdbcTemplate(dataSource);
        sql.execute("create table users (id bigint primary key, status varchar(20), deleted_at timestamptz)");
        sql.execute("insert into users values (1, 'ACTIVE', null), (2, 'ACTIVE', null), (3, 'SUSPENDED', null)");
        var migration = new ResourceDatabasePopulator(new FileSystemResource(Path.of("sql/notification-postgresql.sql")));
        migration.execute(dataSource);
        migration.execute(dataSource);
        var jdbc = new NamedParameterJdbcTemplate(dataSource);
        var manager = new DataSourceTransactionManager(dataSource);
        transaction = new TransactionTemplate(manager);
        inbox = new PostgresNotificationInbox(jdbc, manager);
        outbox = new PostgresNotificationOutbox(jdbc);
        reminders = new PostgresVideoReminderQueue(jdbc, manager, outbox);
        service = new NotificationService(inbox, inbox, reminders, CLOCK);
        worker = new NotificationOutboxWorker(outbox, inbox, service, CLOCK);
    }

    @AfterEach
    void tearDown() {
        if (admin != null) admin.execute("drop schema if exists " + schema + " cascade");
    }

    @Test
    void paginationCountsAllVisibleItemsAndNeverRevealsOtherMembersNotifications() {
        service.record(NotificationEvent.notice(50, NOW));
        service.record(NotificationEvent.personal(Kind.QUESTION_APPROVED, 100, 1, 1, NOW));
        service.record(NotificationEvent.personal(Kind.REPORT_DISMISSED, 102, 2, 2, NOW));
        service.record(NotificationEvent.personal(Kind.QUESTION_REJECTED, 101, 1, 1, NOW.minus(Duration.ofDays(90))));

        var first = service.list(1, null, 1);
        var second = service.list(1, first.nextCursor(), 1);
        assertThat(first.unreadCount()).isEqualTo(2);
        assertThat(first.items()).singleElement().satisfies(item -> assertThat(item.targetId()).isEqualTo(100));
        assertThat(second.items()).singleElement().satisfies(item -> assertThat(item.targetId()).isEqualTo(50));
        assertThat(second.nextCursor()).isNull();
        assertThatThrownBy(() -> service.read(2, first.items().getFirst().id()))
                .isInstanceOfSatisfying(Rejected.class, error -> assertThat(error.failure()).isEqualTo(Failure.NOT_FOUND));
        assertThatThrownBy(() -> service.list(3, null, 20))
                .isInstanceOfSatisfying(Rejected.class, error -> assertThat(error.failure()).isEqualTo(Failure.FORBIDDEN));
    }

    @Test
    void concurrentSharedReadPreservesFirstTimestampAndOtherMembersVersion() throws Exception {
        service.record(NotificationEvent.notice(50, NOW));
        long id = service.list(1, null, 1).items().getFirst().id();
        var before = service.activeVersions(Set.of(1L, 2L, 3L));
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> { start.await(); return inbox.markRead(1, id, NOW.plusSeconds(1)).orElseThrow(); });
            var b = pool.submit(() -> { start.await(); return inbox.markRead(1, id, NOW.plusSeconds(2)).orElseThrow(); });
            start.countDown();
            assertThat(a.get(5, TimeUnit.SECONDS).readAt()).isEqualTo(b.get(5, TimeUnit.SECONDS).readAt());
        }
        assertThat(service.list(1, null, 10).unreadCount()).isZero();
        assertThat(service.list(2, null, 10).unreadCount()).isEqualTo(1);
        assertThat(service.activeVersions(Set.of(1L, 2L, 3L))).containsExactlyInAnyOrderEntriesOf(Map.of(
                1L, new Version(1, 1),
                2L, before.get(2L)));
    }

    @Test
    void rollbackAndAbandonedWorkerLeaseAreSafeToRetry() {
        var notice = NotificationEvent.notice(50, NOW);
        transaction.executeWithoutResult(status -> {
            outbox.append(() -> notice);
            status.setRollbackOnly();
        });
        assertThat(outbox.claim()).isEmpty();

        transaction.executeWithoutResult(status -> outbox.append(() -> notice));
        var claim = outbox.claim().orElseThrow();
        service.record(claim.event());
        assertThat(outbox.claim()).isEmpty();

        sql.update("update notification_outbox set lease_until = current_timestamp - interval '1 second' where id = ?", claim.id());
        var retry = outbox.claim().orElseThrow();
        assertThat(retry.attempts()).isEqualTo(2);
        outbox.finish(claim, false, true, "stale-worker");
        service.record(retry.event());
        outbox.finish(retry, true, false, null);
        assertThat(sql.queryForObject("select last_error from notification_outbox where id = ?", String.class, claim.id())).isNull();
        assertThat(service.list(2, null, 10).items()).hasSize(1);

        inbox.purge(NOW.plus(Duration.ofDays(90)));
        assertThat(inbox.list(2, null, 10, NOW.plus(Duration.ofDays(90))).items()).isEmpty();
        assertThat(service.current(2).shared()).isEqualTo(2);
    }

    @Test
    void reminderUsesTheCurrentDeadlineAndOnlyTargetsSessionsWithVideos() {
        createInterviewTables();
        sql.execute("""
                insert into interview_sessions values
                    (10, '2026-12-02 12:00:00+00', null, null),
                    (11, '2026-12-04 12:00:00+00', null, null),
                    (12, '2026-12-02 12:00:00+00', null, null),
                    (13, '2026-11-29 12:00:00+00', null, null),
                    (14, '2026-12-02 12:00:00+00', null, null)
                """);
        sql.execute("insert into interview values (10, 1), (11, 1), (12, 1), (13, 1), (14, 1), (14, 2)");
        sql.execute("insert into interview_questions values (10, 'a'), (11, 'b'), (13, 'c'), (14, 'd')");
        reminders.enqueueDue(NOW, NOW.plus(Duration.ofHours(72)));
        reminders.enqueueDue(NOW, NOW.plus(Duration.ofHours(72)));
        worker.process();
        assertThat(service.list(1, null, 20).items()).singleElement()
                .satisfies(item -> assertThat(item.targetId()).isEqualTo(10));
        assertThat(service.list(2, null, 20).items()).isEmpty();

        sql.execute("update interview_sessions set video_expires_at = '2026-12-03 12:00:00+00' where id = 10");
        reminders.enqueueDue(NOW, NOW.plus(Duration.ofHours(72)));
        worker.process();
        assertThat(service.list(1, null, 20).items()).hasSize(2);
    }

    @Test
    void delayedWorkerSkipsObsoleteRemindersAndCompletesTheirOutboxEntries() {
        createInterviewTables();
        sql.execute("""
                insert into interview_sessions values
                    (20, '2026-11-30 12:00:01+00', null, null),
                    (21, '2026-12-02 12:00:00+00', null, null),
                    (22, '2026-12-02 12:00:00+00', null, null),
                    (23, '2026-12-02 12:00:00+00', null, null),
                    (24, '2026-12-02 12:00:00+00', null, null)
                """);
        sql.execute("insert into interview values (20, 1), (21, 1), (22, 1), (23, 1), (24, 1)");
        sql.execute("insert into interview_questions values (20, 'a'), (21, 'b'), (22, 'c'), (23, 'd'), (24, 'e')");
        reminders.enqueueDue(NOW, NOW.plus(Duration.ofHours(72)));
        assertThat(sql.queryForObject("select count(*) from notification_outbox", Long.class)).isEqualTo(5);

        var abandoned = outbox.claim().orElseThrow();
        sql.update("update notification_outbox set lease_until = current_timestamp - interval '1 second' where id = ?", abandoned.id());
        sql.update("update interview_sessions set videos_deleted_at = '2026-11-30 12:00:01+00' where id = 21");
        sql.update("update interview_sessions set video_expires_at = '2026-12-03 12:00:00+00' where id = 22");
        sql.update("update interview_questions set video_key = null where session_id = 23");

        var delayed = Clock.offset(CLOCK, Duration.ofSeconds(1));
        var delayedService = new NotificationService(inbox, inbox, reminders, delayed);
        new NotificationOutboxWorker(outbox, inbox, delayedService, delayed).process();

        assertThat(delayedService.list(1, null, 20).items()).singleElement()
                .satisfies(item -> assertThat(item.targetId()).isEqualTo(24));
        assertThat(sql.queryForObject("select count(*) from notification_outbox where done_at is not null", Long.class))
                .isEqualTo(5);
        assertThat(delayedService.current(1).personal()).isEqualTo(1);
    }

    private void createInterviewTables() {
        sql.execute("create table interview_sessions (id bigint primary key, video_expires_at timestamptz, videos_deleted_at timestamptz, deleted_at timestamptz)");
        sql.execute("create table interview (session_id bigint, users_id bigint)");
        sql.execute("create table interview_questions (session_id bigint, video_key text)");
    }
}
