package com.likelion.answerfit.notification.adapter.out.persistence;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.likelion.answerfit.notification.application.port.in.NotificationEvent;
import com.likelion.answerfit.notification.application.port.in.PublishNotificationEvent;
import com.likelion.answerfit.notification.domain.Notification.Kind;

public final class PostgresNotificationOutbox implements PublishNotificationEvent {
    private final NamedParameterJdbcTemplate jdbc;

    public PostgresNotificationOutbox(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void append(Supplier<NotificationEvent> source) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Notification outbox requires the source transaction");
        }
        var event = source.get();
        var params = new MapSqlParameterSource("event", event.eventId())
                .addValue("kind", event.kind().name()).addValue("recipient", event.recipientId(), Types.BIGINT)
                .addValue("target", event.targetId()).addValue("at", Timestamp.from(event.occurredAt()))
                .addValue("expires", event.videoExpiresAt() == null ? null : Timestamp.from(event.videoExpiresAt()), Types.TIMESTAMP);
        jdbc.update("""
                insert into notification_outbox (event_key, schema_version, kind, recipient_id, target_id, occurred_at, video_expires_at)
                values (:event, 1, :kind, :recipient, :target, :at, :expires)
                on conflict (event_key, audience_key) do nothing
                """, params);
    }

    public Optional<Claim> claim() {
        return jdbc.query("""
                with candidate as (
                    select id from notification_outbox where done_at is null and failed_at is null
                        and available_at <= current_timestamp and (lease_until is null or lease_until <= current_timestamp)
                    order by available_at, id limit 1 for update skip locked
                )
                update notification_outbox o set attempts = o.attempts + 1,
                    lease_until = current_timestamp + interval '30 seconds'
                from candidate where o.id = candidate.id returning o.*
                """, Map.of(), (rs, row) -> {
            Timestamp videoExpiry = rs.getTimestamp("video_expires_at");
            return new Claim(rs.getLong("id"), rs.getInt("attempts"), rs.getInt("schema_version"),
                    rs.getString("event_key"), rs.getString("kind"), rs.getObject("recipient_id", Long.class),
                    rs.getLong("target_id"), rs.getTimestamp("occurred_at").toInstant(),
                    videoExpiry == null ? null : videoExpiry.toInstant());
        }).stream().findFirst();
    }

    public void finish(Claim claim, boolean success, boolean terminal, String error) {
        var params = new MapSqlParameterSource("id", claim.id()).addValue("attempt", claim.attempts())
                .addValue("success", success).addValue("terminal", terminal).addValue("error", error, Types.VARCHAR)
                .addValue("delay", Math.min(900, 15 * (1 << Math.min(claim.attempts() - 1, 6))));
        jdbc.update("""
                update notification_outbox set done_at = case when :success then current_timestamp end,
                    failed_at = case when :terminal then current_timestamp end,
                    available_at = current_timestamp + (:delay * interval '1 second'),
                    lease_until = null, last_error = :error
                where id = :id and attempts = :attempt and done_at is null and failed_at is null
                """, params);
    }

    public void purge(Instant cutoff) {
        jdbc.update("""
                delete from notification_outbox where id in (
                    select id from notification_outbox where occurred_at <= :cutoff
                        and (done_at is not null or failed_at is not null)
                    order by occurred_at, id limit 500 for update skip locked
                )
                """, Map.of("cutoff", Timestamp.from(cutoff)));
    }

    public record Claim(long id, int attempts, int schemaVersion, String eventKey, String kind, Long recipientId,
            long targetId, Instant occurredAt, Instant videoExpiresAt) {
        public NotificationEvent event() {
            if (schemaVersion != 1) throw new IllegalArgumentException("Unsupported notification event version");
            return new NotificationEvent(eventKey, Kind.valueOf(kind), recipientId, targetId, occurredAt, videoExpiresAt);
        }
    }
}
