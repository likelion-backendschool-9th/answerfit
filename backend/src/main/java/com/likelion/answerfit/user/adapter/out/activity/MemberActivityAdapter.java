package com.likelion.answerfit.user.adapter.out.activity;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.user.application.port.out.MemberActivityPort;

import lombok.RequiredArgsConstructor;

/**
 * 다른 도메인의 테이블에서 회원 활동 수를 센다. 읽기만 한다.
 * 질문은 questions.author_id, 면접은 회차(interview_sessions)의 섹션(interview)에 있는 users_id로 센다.
 * 한 회차에 섹션이 여럿이어도 회차 하나를 면접 1회로 본다. 취소했거나 지운 회차는 세지 않는다.
 * TODO: question·interview 도메인에 회원별 수를 주는 in 포트가 생기면 그쪽으로 옮긴다.
 *  지금은 그쪽 스키마가 바뀌어도 컴파일 오류 없이 여기만 깨지므로, 테이블을 바꿀 때 AdminMemberIntegrationTest를 같이 돌린다
 */
@Component
@RequiredArgsConstructor
public class MemberActivityAdapter implements MemberActivityPort {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public Map<Long, Long> questionCountsByMember() {
        Map<Long, Long> counts = new HashMap<>();
        jdbc.query("""
                select author_id, count(*) as total from questions
                where author_id is not null and deleted_at is null
                group by author_id
                """, Map.of(), rs -> {
            counts.put(rs.getLong("author_id"), rs.getLong("total"));
        });
        return counts;
    }

    @Override
    public Map<Long, Long> interviewCountsByMember() {
        Map<Long, Long> counts = new HashMap<>();
        jdbc.query("""
                select i.users_id, count(distinct s.id) as total
                from interview i join interview_sessions s on s.id = i.session_id
                where s.status <> 'CANCELLED' and s.deleted_at is null
                group by i.users_id
                """, Map.of(), rs -> {
            counts.put(rs.getLong("users_id"), rs.getLong("total"));
        });
        return counts;
    }

    @Override
    public long countInterviewsSince(Instant from) {
        Long count = jdbc.queryForObject("""
                select count(*) from interview_sessions s
                where s.status <> 'CANCELLED' and s.deleted_at is null and s.started_at >= :from
                """, Map.of("from", Timestamp.from(from)), Long.class);
        return count == null ? 0 : count;
    }

    /** 하루 이용 한도용. 시작한 회차는 취소했거나 지웠어도 센다(시작하면 비용이 들고, 지워서 횟수를 되돌리지 못하게) */
    @Override
    public long countInterviewsSince(Long userId, Instant from) {
        Long count = jdbc.queryForObject("""
                select count(distinct s.id) from interview i join interview_sessions s on s.id = i.session_id
                where i.users_id = :user and s.started_at >= :from
                """, Map.of("user", userId, "from", Timestamp.from(from)), Long.class);
        return count == null ? 0 : count;
    }
}
