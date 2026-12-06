package com.likelion.answerfit.notification.adapter.out.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.likelion.answerfit.notification.application.port.in.NotificationEvent;
import com.likelion.answerfit.notification.application.port.in.NotificationInboxUseCase.Cursor;
import com.likelion.answerfit.notification.application.port.in.NotificationInboxUseCase.Page;
import com.likelion.answerfit.notification.application.port.in.NotificationInboxUseCase.ReadResult;
import com.likelion.answerfit.notification.application.port.in.WatchNotificationInbox.Version;
import com.likelion.answerfit.notification.application.port.out.NotificationInboxStore;
import com.likelion.answerfit.notification.application.port.out.NotificationMemberPort;
import com.likelion.answerfit.notification.domain.Notification;

public final class PostgresNotificationInbox implements NotificationInboxStore, NotificationMemberPort {
    private static final String VISIBLE = """
            n.audience_key in (0, :member) and n.expires_at > :now
            and exists (select 1 from users u where u.id = :member and u.status = 'ACTIVE' and u.deleted_at is null)
            """.strip();
    private static final String JOIN_READS = """
            from notifications n left join notification_reads r on r.notification_id = n.id and r.member_id = :member
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate write;
    private final TransactionTemplate snapshot;

    public PostgresNotificationInbox(NamedParameterJdbcTemplate jdbc, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.write = new TransactionTemplate(transactions);
        this.snapshot = new TransactionTemplate(transactions);
        snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        snapshot.setReadOnly(true);
    }

    @Override
    public Set<Long> activeMembers(Set<Long> memberIds) {
        if (memberIds.isEmpty()) return Set.of();
        return Set.copyOf(jdbc.queryForList("""
                select id from users where id in (:members) and status = 'ACTIVE' and deleted_at is null
                """, Map.of("members", memberIds), Long.class));
    }

    @Override
    public Page list(long memberId, Cursor cursor, int limit, Instant now) {
        return snapshot.execute(status -> {
            var params = inboxParams(memberId, now).addValue("limit", limit + 1);
            String cursorClause = "";
            if (cursor != null) {
                params.addValue("at", Timestamp.from(cursor.occurredAt())).addValue("id", cursor.id());
                cursorClause = " and (n.occurred_at, n.id) < (:at, :id)";
            }
            List<Notification> items = jdbc.query("""
                    select n.id, n.kind, n.content, n.target_id, n.occurred_at, r.read_at
                    """ + JOIN_READS + " where " + VISIBLE + cursorClause
                    + " order by n.occurred_at desc, n.id desc limit :limit", params, (rs, row) -> {
                Timestamp read = rs.getTimestamp("read_at");
                return new Notification(rs.getLong("id"), Notification.Kind.valueOf(rs.getString("kind")),
                        rs.getString("content"), rs.getLong("target_id"), rs.getTimestamp("occurred_at").toInstant(),
                        read == null ? null : read.toInstant());
            });
            Cursor next = null;
            if (items.size() > limit) {
                items = items.subList(0, limit);
                Notification last = items.getLast();
                next = new Cursor(last.occurredAt(), last.id());
            }
            return new Page(List.copyOf(items), unreadCount(params), next);
        });
    }

    @Override
    public Optional<ReadResult> markRead(long memberId, long notificationId, Instant now) {
        return write.execute(status -> {
            var params = inboxParams(memberId, now).addValue("id", notificationId);
            int inserted = jdbc.update("""
                    insert into notification_reads (notification_id, member_id, read_at)
                    select n.id, :member, :now from notifications n where
                    """ + VISIBLE + """
                     and n.id = :id for key share of n
                    on conflict (notification_id, member_id) do nothing
                    """, params);
            if (inserted != 0) bump(memberId);
            return jdbc.query("""
                    select r.read_at
                    """ + JOIN_READS + " where " + VISIBLE + " and n.id = :id and r.read_at is not null",
                    params, (rs, row) -> rs.getTimestamp("read_at").toInstant()).stream().findFirst()
                    .map(readAt -> new ReadResult(notificationId, readAt, unreadCount(params)));
        });
    }

    @Override
    public void save(NotificationEvent event, String content, Instant expiresAt) {
        write.executeWithoutResult(status -> {
            var params = new MapSqlParameterSource("event", event.eventId())
                    .addValue("recipient", event.recipientId(), java.sql.Types.BIGINT)
                    .addValue("kind", event.kind().name()).addValue("content", content).addValue("target", event.targetId())
                    .addValue("at", Timestamp.from(event.occurredAt())).addValue("expires", Timestamp.from(expiresAt));
            int inserted = jdbc.update("""
                    insert into notifications (source_event_id, recipient_id, kind, content, target_id, occurred_at, expires_at)
                    select :event, :recipient, :kind, :content, :target, :at, :expires
                    where :recipient is null or exists (select 1 from users where id = :recipient and deleted_at is null)
                    on conflict (source_event_id, audience_key) do nothing
                    """, params);
            if (inserted != 0) bump(event.recipientId() == null ? 0 : event.recipientId());
        });
    }

    @Override
    public Optional<String> adminMessage(long messageId) {
        return jdbc.query("""
                select case when m.recipient_id is null then m.content else u.nickname || ': ' || m.content end
                from admin_messages m join users u on u.id = m.sender_id where m.id = :id
                """, Map.of("id", messageId), (rs, row) -> rs.getString(1)).stream().findFirst();
    }

    @Override
    public Map<Long, Version> versions(Set<Long> memberIds) {
        if (memberIds.isEmpty()) return Map.of();
        var values = new HashMap<Long, Long>();
        jdbc.query("""
                select audience_key, version from notification_inbox_versions
                where audience_key = 0 or audience_key in (:members)
                """, Map.of("members", memberIds), rs -> {
            values.put(rs.getLong("audience_key"), rs.getLong("version"));
        });
        long shared = values.getOrDefault(0L, 0L);
        Map<Long, Version> result = new HashMap<>();
        for (long memberId : memberIds) result.put(memberId, new Version(values.getOrDefault(memberId, 0L), shared));
        return result;
    }

    public void purge(Instant now) {
        write.executeWithoutResult(status -> {
            List<Long> affected = jdbc.queryForList("""
                    with expired as (
                        select id from notifications where expires_at <= :now
                        order by expires_at, id limit 500 for update skip locked
                    ), removed as (
                        delete from notifications n using expired where n.id = expired.id returning n.audience_key
                    )
                    select distinct audience_key from removed order by audience_key
                    """, Map.of("now", Timestamp.from(now)), Long.class);
            affected.forEach(this::bump);
        });
    }

    private long unreadCount(MapSqlParameterSource params) {
        return jdbc.queryForObject("select count(*) " + JOIN_READS + " where " + VISIBLE + " and r.read_at is null",
                params, Long.class);
    }

    private static MapSqlParameterSource inboxParams(long memberId, Instant now) {
        return new MapSqlParameterSource("member", memberId).addValue("now", Timestamp.from(now));
    }

    private void bump(long audience) {
        jdbc.update("""
                insert into notification_inbox_versions (audience_key, version) values (:audience, 1)
                on conflict (audience_key) do update set version = notification_inbox_versions.version + 1
                """, Map.of("audience", audience));
    }
}
