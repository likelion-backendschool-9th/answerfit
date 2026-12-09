package com.likelion.answerfit.aitoken.adapter.out.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

import org.springframework.transaction.annotation.Transactional;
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
    @Transactional
    public void add(Instant hour, List<TaskUsage> usage) {
        var at = Timestamp.from(hour);
        for (var item : usage) {
            if (update(at, item) == 0) {
                jdbc.update(INSERT, at, item.provider(), item.task(), item.requests(), item.retried(), item.failed(),
                        item.inputTokens(), item.outputTokens());
            }
        }
    }

    @Override
    @Transactional
    public void addSnapshot(String source, Instant hour, List<TaskUsage> usage) {
        for (var item : usage) {
            String id = source + ":" + item.provider() + ":" + item.task();
            var previous = jdbc.query("""
                    select requests, retried, failed, input_tokens, output_tokens
                    from ai_usage_checkpoints where id = ? for update
                    """, (rs, row) -> new long[] {rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5)}, id);
            long[] old;
            if (previous.isEmpty()) {
                // 처음 만드는 두 요청이 겹쳐 INSERT가 실패하면 트랜잭션 전체를 되돌리고 다음 누적값으로 재시도한다.
                jdbc.update("""
                        insert into ai_usage_checkpoints (id, requests, retried, failed, input_tokens, output_tokens)
                        values (?, 0, 0, 0, 0, 0)
                        """, id);
                old = new long[5];
            } else {
                old = previous.getFirst();
            }
            long[] now = {item.requests(), item.retried(), item.failed(), item.inputTokens(), item.outputTokens()};
            for (int i = 0; i < now.length; i++) now[i] = Math.max(now[i], old[i]);
            add(hour, List.of(new TaskUsage(item.provider(), item.task(), now[0] - old[0], now[1] - old[1],
                    now[2] - old[2], now[3] - old[3], now[4] - old[4])));
            jdbc.update("""
                    update ai_usage_checkpoints set requests = ?, retried = ?, failed = ?, input_tokens = ?, output_tokens = ?
                    where id = ?
                    """, now[0], now[1], now[2], now[3], now[4], id);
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
