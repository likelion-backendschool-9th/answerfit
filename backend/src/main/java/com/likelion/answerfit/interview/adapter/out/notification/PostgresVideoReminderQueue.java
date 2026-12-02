package com.likelion.answerfit.interview.adapter.out.notification;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.likelion.answerfit.interview.application.port.out.VideoReminderQueue;
import com.likelion.answerfit.notification.application.port.in.NotificationEvent;
import com.likelion.answerfit.notification.application.port.in.PublishNotificationEvent;
import com.likelion.answerfit.notification.application.port.out.VideoReminderGuard;
import com.likelion.answerfit.notification.domain.Notification.Kind;

@Component
@ConditionalOnProperty(name = "answerfit.notification.enabled", havingValue = "true")
public final class PostgresVideoReminderQueue implements VideoReminderQueue, VideoReminderGuard {
    private static final String OWNED_SESSION = """
            from interview_sessions s
            join lateral (
                select min(i.users_id) as id from interview i where i.session_id = s.id
                having min(i.users_id) = max(i.users_id)
            ) owner on true
            """;
    private static final String VIDEO_AVAILABLE = """
            s.videos_deleted_at is null and s.deleted_at is null
            and exists (select 1 from interview_questions q where q.session_id = s.id and q.video_key is not null)
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final PublishNotificationEvent notifications;

    public PostgresVideoReminderQueue(NamedParameterJdbcTemplate jdbc, PlatformTransactionManager transactions,
            PublishNotificationEvent notifications) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactions);
        this.notifications = notifications;
    }

    @Override
    public void enqueueDue(Instant now, Instant through) {
        transaction.executeWithoutResult(status -> {
            var pending = jdbc.query("""
                    select s.id, s.video_expires_at, owner.id as member_id, key.value as event_key
                    """ + OWNED_SESSION + """
                    cross join lateral (
                        select 'VIDEO_EXPIRING:' || s.id || ':' ||
                            (extract(epoch from s.video_expires_at) * 1000000)::bigint as value
                    ) key
                    where s.video_expires_at > :now and s.video_expires_at <= :through and
                    """ + VIDEO_AVAILABLE + """
                        and not exists (select 1 from notification_outbox o
                            where o.event_key = key.value and o.audience_key = owner.id)
                    order by s.video_expires_at, s.id limit 100 for update of s skip locked
                    """, Map.of("now", Timestamp.from(now), "through", Timestamp.from(through)),
                    (rs, row) -> new NotificationEvent(rs.getString("event_key"), Kind.VIDEO_EXPIRING,
                            rs.getLong("member_id"), rs.getLong("id"), now, rs.getTimestamp("video_expires_at").toInstant()));
            pending.forEach(event -> notifications.append(() -> event));
        });
    }

    @Override
    public void whenCurrent(long sessionId, long memberId, Instant expectedExpiry, Runnable save) {
        transaction.executeWithoutResult(status -> {
            var params = Map.of("id", sessionId, "member", memberId, "expiry", Timestamp.from(expectedExpiry));
            var sessions = jdbc.queryForList("select s.id\n" + OWNED_SESSION + """
                    where s.id = :id and owner.id = :member and s.video_expires_at = :expiry and
                    """ + VIDEO_AVAILABLE + "for update of s", params, Long.class);
            if (!sessions.isEmpty()) save.run();
        });
    }
}
