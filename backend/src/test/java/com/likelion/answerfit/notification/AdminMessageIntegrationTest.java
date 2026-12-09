package com.likelion.answerfit.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.auth.application.port.out.AccessTokenPort;
import com.likelion.answerfit.notification.application.port.in.NotificationEvent;
import com.likelion.answerfit.notification.application.port.in.PublishNotificationEvent;
import com.likelion.answerfit.notification.domain.Notification.Kind;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.User;

// 권한 확인 테스트 포함: 지우지 않는다 (docs/testing.md)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminMessageIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserPort users;
    @Autowired private AccessTokenPort tokens;
    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private PublishNotificationEvent notifications;

    private User admin;
    private User other;
    private User member;

    @BeforeEach
    void setUp() {
        admin = users.save(User.createAdmin("boss@example.com", "운영자"));
        other = users.save(User.createAdmin("ops@example.com", "운영팀"));
        member = users.save(User.createSocial("jiwoo@example.com", "지우"));
    }

    private String bearer(User user) {
        return "Bearer " + tokens.issue(user.getId(), user.getRole());
    }

    private ResultActions send(User sender, String path, String content) throws Exception {
        return mvc.perform(post(path).header("Authorization", bearer(sender)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"content\":\"" + content + "\"}"));
    }

    @SuppressWarnings("unchecked")
    private List<NotificationEvent> appended() {
        ArgumentCaptor<Supplier<NotificationEvent>> events = ArgumentCaptor.forClass(Supplier.class);
        verify(notifications, atLeastOnce()).append(events.capture());
        return events.getAllValues().stream().map(Supplier::get).toList();
    }

    @Test
    void 관리자가_아니면_403이고_토큰이_없으면_401() throws Exception {
        send(member, "/api/v1/admin/messages", "안내").andExpect(status().isForbidden());
        send(member, "/api/v1/admin/admins/" + admin.getId() + "/messages", "안내").andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/messages").header("Authorization", bearer(member))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/messages")).andExpect(status().isUnauthorized());
        verify(notifications, never()).append(ArgumentMatchers.any());
    }

    @Test
    void 회원_전체에게_보내면_받는_사람_없는_알림과_이력을_남기고_목록에_보인다() throws Exception {
        send(admin, "/api/v1/admin/messages", "  오늘 밤 10시에 점검해요. ").andExpect(status().isOk());

        var event = appended().getFirst();
        assertThat(event.kind()).isEqualTo(Kind.ADMIN_MESSAGE);
        assertThat(event.recipientId()).isNull();
        assertThat(event.eventId()).isEqualTo("ADMIN_MESSAGE:" + event.targetId());
        mvc.perform(get("/api/v1/admin/messages").header("Authorization", bearer(admin))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].content").value("오늘 밤 10시에 점검해요."))
                .andExpect(jsonPath("$.data[0].sender").value("운영자"));
        assertThat(jdbc.queryForList("select action from admin_audit_logs where actor_id = ?", String.class, admin.getId()))
                .contains("MESSAGE_SEND_ALL");
    }

    @Test
    void 관리자_한_명에게_보내면_그_관리자의_알림만_남고_전체_목록에는_없다() throws Exception {
        send(admin, "/api/v1/admin/admins/" + other.getId() + "/messages", "신고 확인 부탁해요").andExpect(status().isOk());

        var event = appended().getFirst();
        assertThat(event.recipientId()).isEqualTo(other.getId());
        mvc.perform(get("/api/v1/admin/messages").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.data.length()").value(0));
        assertThat(jdbc.queryForList("select target from admin_audit_logs where action = 'MESSAGE_SEND_ADMIN'", String.class))
                .containsExactly("운영팀");
    }

    @Test
    void 자기_자신_관리자가_아닌_회원_잘못된_글은_보내지_않는다() throws Exception {
        String path = "/api/v1/admin/admins/" + other.getId() + "/messages";
        send(admin, "/api/v1/admin/admins/" + admin.getId() + "/messages", "안내").andExpect(status().isBadRequest());
        send(admin, "/api/v1/admin/admins/" + member.getId() + "/messages", "안내").andExpect(status().isConflict());
        send(admin, "/api/v1/admin/admins/abc/messages", "안내").andExpect(status().isNotFound());
        send(admin, path, "   ").andExpect(status().isBadRequest());
        send(admin, path, "첫 줄\n둘째 줄").andExpect(status().isBadRequest());
        send(admin, path, "가".repeat(201)).andExpect(status().isBadRequest());
        send(admin, path, "가".repeat(200)).andExpect(status().isOk());

        assertThat(appended()).hasSize(1);
    }
}
