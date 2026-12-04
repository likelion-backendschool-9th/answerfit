package com.likelion.answerfit.audit.adapter.out.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.audit.application.port.in.AdminAction;
import com.likelion.answerfit.audit.application.port.in.AdminAuditUseCase.Item;
import com.likelion.answerfit.audit.application.port.in.AdminAuditUseCase.Page;
import com.likelion.answerfit.audit.application.port.in.AdminAuditUseCase.Query;
import com.likelion.answerfit.audit.application.port.in.RecordAdminAction.Entry;
import com.likelion.answerfit.audit.application.port.out.AdminAuditStore;

/** JdbcTemplate은 조치를 처리하는 트랜잭션의 연결을 함께 쓴다 */
@Component
class JdbcAdminAuditStore implements AdminAuditStore {

    private final NamedParameterJdbcTemplate jdbc;

    JdbcAdminAuditStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void save(Entry entry, Instant at) {
        jdbc.update("""
                insert into admin_audit_logs (occurred_at, actor_id, action, target_id, target, reason, detail)
                values (:at, :actor, :action, :targetId, :target, :reason, :detail)
                """, new MapSqlParameterSource().addValue("at", Timestamp.from(at)).addValue("actor", entry.actorId())
                .addValue("action", entry.action().name()).addValue("targetId", entry.targetId())
                .addValue("target", entry.target()).addValue("reason", entry.reason()).addValue("detail", entry.detail()));
    }

    @Override
    public int deleteBefore(Instant cutoff) {
        return jdbc.update("delete from admin_audit_logs where occurred_at < :cutoff",
                new MapSqlParameterSource("cutoff", Timestamp.from(cutoff)));
    }

    @Override
    public Page search(Query query) {
        var params = new MapSqlParameterSource();
        List<String> where = new ArrayList<>();
        if (query.actorId() != null) {
            where.add("a.actor_id = :actor");
            params.addValue("actor", query.actorId());
        }
        if (query.action() != null) {
            where.add("a.action = :action");
            params.addValue("action", query.action().name());
        }
        if (query.from() != null) {
            where.add("a.occurred_at >= :from");
            params.addValue("from", Timestamp.from(query.from()));
        }
        if (query.to() != null) {
            where.add("a.occurred_at < :to");
            params.addValue("to", Timestamp.from(query.to()));
        }
        String filter = where.isEmpty() ? "" : " where " + String.join(" and ", where);
        long total = jdbc.queryForObject("select count(*) from admin_audit_logs a" + filter, params, Long.class);
        params.addValue("limit", query.pageSize()).addValue("offset", (long) (query.page() - 1) * query.pageSize());
        // 탈퇴한 관리자도 행이 남아 닉네임("탈퇴회원")이 보인다
        List<Item> items = jdbc.query("""
                select a.id, a.occurred_at, a.actor_id, u.nickname, a.action, a.target_id, a.target, a.reason, a.detail
                from admin_audit_logs a left join users u on u.id = a.actor_id%s
                order by a.occurred_at desc, a.id desc limit :limit offset :offset
                """.formatted(filter), params, (row, index) -> new Item(row.getLong("id"),
                row.getTimestamp("occurred_at").toInstant(), row.getLong("actor_id"), row.getString("nickname"),
                AdminAction.valueOf(row.getString("action")), row.getString("target_id"), row.getString("target"),
                row.getString("reason"), row.getString("detail")));
        return new Page(items, query.page(), query.pageSize(), total);
    }
}
