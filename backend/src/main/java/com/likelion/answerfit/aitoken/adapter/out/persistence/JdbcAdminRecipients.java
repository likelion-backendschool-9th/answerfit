package com.likelion.answerfit.aitoken.adapter.out.persistence;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.aitoken.application.port.out.AdminRecipientsPort;

@Component
class JdbcAdminRecipients implements AdminRecipientsPort {

    private final JdbcTemplate jdbc;

    JdbcAdminRecipients(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Long> activeAdminIds() {
        return jdbc.queryForList("""
                select id from users where role = 'ADMIN' and status = 'ACTIVE' and deleted_at is null order by id
                """, Long.class);
    }
}
