package com.likelion.answerfit.notification.adapter.out.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.notification.application.port.in.AdminMessageUseCase.Sent;
import com.likelion.answerfit.notification.application.port.out.AdminMessageStore;

@Component
class JdbcAdminMessageStore implements AdminMessageStore {

    private final NamedParameterJdbcTemplate jdbc;

    JdbcAdminMessageStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public long save(long senderId, Long recipientId, String content, Instant at) {
        var keys = new GeneratedKeyHolder();
        jdbc.update("""
                insert into admin_messages (sender_id, recipient_id, content, sent_at) values (:sender, :recipient, :content, :at)
                """, new MapSqlParameterSource("sender", senderId).addValue("recipient", recipientId, java.sql.Types.BIGINT)
                .addValue("content", content).addValue("at", Timestamp.from(at)), keys, new String[] {"id"});
        return keys.getKey().longValue();
    }

    @Override
    public List<Sent> recentBroadcasts(int limit) {
        return jdbc.query("""
                select m.id, u.nickname, m.content, m.sent_at from admin_messages m join users u on u.id = m.sender_id
                where m.recipient_id is null order by m.sent_at desc, m.id desc limit :limit
                """, Map.of("limit", limit), (rs, row) -> new Sent(rs.getLong("id"), rs.getString("nickname"),
                rs.getString("content"), rs.getTimestamp("sent_at").toInstant()));
    }

    @Override
    public Optional<String> activeAdminNickname(long memberId) {
        return jdbc.query("""
                select nickname from users where id = :id and role = 'ADMIN' and status = 'ACTIVE' and deleted_at is null
                """, Map.of("id", memberId), (rs, row) -> rs.getString(1)).stream().findFirst();
    }
}
