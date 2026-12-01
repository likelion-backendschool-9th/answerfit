package com.likelion.answerfit.user.adapter.out.activity;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.user.application.port.out.MemberActivityPort;

import lombok.RequiredArgsConstructor;

/**
 * 다른 도메인의 테이블에서 회원 활동 수를 센다. 읽기만 한다.
 * 질문은 questions.author_id로 센다. 면접 회차(interview_sessions)에는 아직 회원 연결이 없어 면접 수는 0이다.
 * 면접에 회원이 연결되면 이 어댑터만 바꾼다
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
        return Map.of();
    }

    @Override
    public long countInterviewsSince(Instant from) {
        return 0;
    }

    @Override
    public long countInterviewsSince(Long userId, Instant from) {
        return 0;
    }
}
