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
        return jdbc.query("select started_at, status, company_type from interview_sessions where started_at >= :from",
                Map.of("from", Timestamp.from(from)),
                (rs, row) -> new Interview(rs.getTimestamp("started_at").toInstant(), rs.getString("status"), rs.getString("company_type")));
    }

    @Override
    public Visits visitsSince(LocalDate from) {
        return jdbc.queryForObject("""
                select count(*) as members, coalesce(sum(case when days >= 2 then 1 else 0 end), 0) as returning_members
                from (select user_id, count(*) as days from user_daily_activities where activity_date >= :from group by user_id) visits
                """, Map.of("from", Date.valueOf(from)), (rs, row) -> new Visits(rs.getLong("members"), rs.getLong("returning_members")));
    }

    @Override
    public long interviewersSince(Instant started, LocalDate activeFrom) {
        Long count = jdbc.queryForObject("""
                select count(distinct i.users_id) from interview i join interview_sessions s on s.id = i.session_id
                where s.started_at >= :started
                  and exists (select 1 from user_daily_activities a where a.user_id = i.users_id and a.activity_date >= :active)
                """, Map.of("started", Timestamp.from(started), "active", Date.valueOf(activeFrom)), Long.class);
        return count == null ? 0 : count;
    }

    @Override
    public Map<String, Long> sectionTypesSince(Instant from) {
        Map<String, Long> result = new HashMap<>();
        jdbc.query("""
                select i.interview_type, count(*) as sections from interview i join interview_sessions s on s.id = i.session_id
                where s.started_at >= :from group by i.interview_type
                """, Map.of("from", Timestamp.from(from)), rs -> {
                    result.put(rs.getString("interview_type"), rs.getLong("sections"));
                });
        return result;
    }

    private List<Instant> instants(String sql, Instant from) {
        return jdbc.query(sql, Map.of("from", Timestamp.from(from)), (rs, row) -> rs.getTimestamp(1).toInstant());
    }
}
