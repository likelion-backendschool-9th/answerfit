package com.likelion.answerfit.user.adapter.out.persistence;

import java.time.LocalDate;
import java.util.Map;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.user.application.port.out.DailyActivityPort;

@Component
class JdbcDailyActivityAdapter implements DailyActivityPort {

    private final NamedParameterJdbcTemplate jdbc;

    JdbcDailyActivityAdapter(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void insertIfAbsent(long userId, LocalDate day) {
        try {
            jdbc.update("""
                    insert into user_daily_activities (user_id, activity_date)
                    select :userId, :day where not exists
                        (select 1 from user_daily_activities where user_id = :userId and activity_date = :day)
                    """, Map.of("userId", userId, "day", day));
        } catch (DuplicateKeyException sameMomentOnAnotherRequest) {
            // 다른 요청이 먼저 남겼다
        }
    }

    @Override
    public int deleteBefore(LocalDate day) {
        return jdbc.update("delete from user_daily_activities where activity_date < :day", Map.of("day", day));
    }
}
