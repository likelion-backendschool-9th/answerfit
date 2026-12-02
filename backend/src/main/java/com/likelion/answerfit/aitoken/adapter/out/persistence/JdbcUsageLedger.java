package com.likelion.answerfit.aitoken.adapter.out.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort.TaskUsage;
import com.likelion.answerfit.aitoken.application.port.out.UsageLedgerPort;

@Component
class JdbcUsageLedger implements UsageLedgerPort {

    private static final String ADD = """
            update ai_usage_hourly set requests = requests + ?, retried = retried + ?, failed = failed + ?,
              input_tokens = input_tokens + ?, output_tokens = output_tokens + ?
            where hour_start = ? and provider = ? and task = ?
            """;
    private static final String INSERT = """
            insert into ai_usage_hourly (hour_start, provider, task, requests, retried, failed, input_tokens, output_tokens)
            values (?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private final JdbcTemplate jdbc;

    JdbcUsageLedger(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void add(Instant hour, List<TaskUsage> usage) {
        var at = Timestamp.from(hour);
        for (var item : usage) {
            if (update(at, item) > 0) continue;
            try {
                jdbc.update(INSERT, at, item.provider(), item.task(), item.requests(), item.retried(), item.failed(),
                        item.inputTokens(), item.outputTokens());
            } catch (DuplicateKeyException raced) {
                // 알림 작업기와 화면이 같은 시간에 처음 넣으면 한쪽이 진다. 그쪽은 더하기로 바꾼다.
                update(at, item);
            }
        }
    }

    private int update(Timestamp at, TaskUsage item) {
        return jdbc.update(ADD, item.requests(), item.retried(), item.failed(), item.inputTokens(), item.outputTokens(), at,
                item.provider(), item.task());
    }

    @Override
    public List<HourUsage> rows(Instant from, Instant to) {
        return jdbc.query("""
                select hour_start, provider, task, requests, retried, failed, input_tokens, output_tokens
                from ai_usage_hourly where hour_start >= ? and hour_start < ? order by hour_start
                """, (rs, row) -> new HourUsage(rs.getTimestamp("hour_start").toInstant(), new TaskUsage(rs.getString("provider"),
                rs.getString("task"), rs.getLong("requests"), rs.getLong("retried"), rs.getLong("failed"),
                rs.getLong("input_tokens"), rs.getLong("output_tokens"))), Timestamp.from(from), Timestamp.from(to));
    }
}
