package com.likelion.answerfit.aitoken;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.aitoken.application.port.out.AdminRecipientsPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.User;

@SpringBootTest
@Transactional
class AdminRecipientsTest {

    @Autowired private AdminRecipientsPort admins;
    @Autowired private UserPort users;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void 정지되지_않은_관리자만_받는다() {
        jdbc.update("update users set status = 'SUSPENDED' where role = 'ADMIN'");
        var active = users.save(User.createAdmin("boss@example.com", "운영자"));
        var suspended = users.save(User.createAdmin("old@example.com", "예전운영자"));
        users.save(User.createSocial("member@kakao.com", "회원"));
        jdbc.update("update users set status = 'SUSPENDED' where id = ?", suspended.getId());

        assertThat(admins.activeAdminIds()).containsExactly(active.getId());
    }
}
