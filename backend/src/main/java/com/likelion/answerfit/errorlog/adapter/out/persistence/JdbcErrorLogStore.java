package com.likelion.answerfit.errorlog.adapter.out.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.errorlog.application.port.in.ErrorLogUseCase.Item;
import com.likelion.answerfit.errorlog.application.port.in.ErrorLogUseCase.Page;
import com.likelion.answerfit.errorlog.application.port.in.ErrorLogUseCase.Query;
import com.likelion.answerfit.errorlog.application.port.out.ErrorLogStore;

@Component
class JdbcErrorLogStore implements ErrorLogStore {

    private static final String INSERT = """
            insert into error_logs (occurred_at, source, level, logger, message, exception, ai_boot_id, ai_seq)
            values (:at, :source, :level, :logger, :message, :exception, :bootId, :seq)
            """;

    private final NamedParameterJdbcTemplate jdbc;

    JdbcErrorLogStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void saveAll(List<Entry> entries) {
        var rows = entries.stream().map(entry -> new MapSqlParameterSource()
                .addValue("at", Timestamp.from(entry.at())).addValue("source", entry.source())
                .addValue("level", entry.level()).addValue("logger", entry.logger())
                .addValue("message", entry.message()).addValue("exception", entry.exception())
                .addValue("bootId", entry.aiBootId()).addValue("seq", entry.aiSeq())).toArray(MapSqlParameterSource[]::new);
        jdbc.batchUpdate(INSERT, rows);
    }

    @Override
    public Page search(Query query) {
        var params = new MapSqlParameterSource();
        List<String> where = new ArrayList<>();
        if (query.level() != null) {
            where.add("level = :level");
            params.addValue("level", query.level());
        }
        if (query.source() != null) {
            where.add("source = :source");
            params.addValue("source", query.source());
        }
        if (query.from() != null) {
            where.add("occurred_at >= :from");
            params.addValue("from", Timestamp.from(query.from()));
        }
        if (query.to() != null) {
            where.add("occurred_at < :to");
            params.addValue("to", Timestamp.from(query.to()));
        }
        String filter = where.isEmpty() ? "" : " where " + String.join(" and ", where);
        long total = jdbc.queryForObject("select count(*) from error_logs" + filter, params, Long.class);
        params.addValue("limit", query.pageSize()).addValue("offset", (long) (query.page() - 1) * query.pageSize());
        List<Item> items = jdbc.query("""
                select id, occurred_at, source, level, logger, message, exception from error_logs%s
                order by occurred_at desc, id desc limit :limit offset :offset
                """.formatted(filter), params, (row, index) -> new Item(row.getLong("id"),
                row.getTimestamp("occurred_at").toInstant(), row.getString("source"), row.getString("level"),
                row.getString("logger"), row.getString("message"), row.getString("exception")));
        return new Page(items, query.page(), query.pageSize(), total);
    }

    @Override
    public Optional<AiCursor> lastAiCursor() {
        return jdbc.query("""
                select ai_boot_id, ai_seq from error_logs where source = 'AI' and ai_seq is not null
                order by id desc limit 1
                """, new MapSqlParameterSource(), (row, index) -> new AiCursor(row.getString("ai_boot_id"),
                row.getLong("ai_seq"))).stream().findFirst();
    }

    @Override
    public int deleteBefore(Instant cutoff) {
        return jdbc.update("delete from error_logs where occurred_at < :cutoff",
                new MapSqlParameterSource("cutoff", Timestamp.from(cutoff)));
    }
}
