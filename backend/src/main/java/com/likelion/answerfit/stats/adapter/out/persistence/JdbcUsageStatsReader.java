package com.likelion.answerfit.stats.adapter.out.persistence;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.stats.application.port.out.UsageStatsReadPort;

/** 회원·면접 표를 읽기만 한다 */
@Component
class JdbcUsageStatsReader implements UsageStatsReadPort {

    private final NamedParameterJdbcTemplate jdbc;

    JdbcUsageStatsReader(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Instant> signupsSince(Instant from) {
        return instants("select created_at from users where created_at >= :from", from);
    }

    @Override
    public List<Instant> withdrawalsSince(Instant from) {
        return instants("select deleted_at from users where deleted_at >= :from", from);
    }

    @Override
    public Map<LocalDate, Long> activeMembersSince(LocalDate from) {
        Map<LocalDate, Long> result = new HashMap<>();
        jdbc.query("""
                select activity_date, count(*) as members from user_daily_activities
                where activity_date >= :from group by activity_date
                """, Map.of("from", Date.valueOf(from)),
                rs -> {
                    result.put(rs.getDate("activity_date").toLocalDate(), rs.getLong("members"));
                });
        return result;
    }

    @Override
    public List<Interview> interviewsSince(Instant from) {
        return jdbc.query("select started_at, status from interview_sessions where started_at >= :from",
                Map.of("from", Timestamp.from(from)),
                (rs, row) -> new Interview(rs.getTimestamp("started_at").toInstant(), "COMPLETED".equals(rs.getString("status"))));
    }

    private List<Instant> instants(String sql, Instant from) {
        return jdbc.query(sql, Map.of("from", Timestamp.from(from)), (rs, row) -> rs.getTimestamp(1).toInstant());
    }
}
