package com.likelion.answerfit.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.audit.application.port.in.AdminAuditUseCase;
import com.likelion.answerfit.auth.application.port.out.AccessTokenPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.User;

// 권한 확인 테스트 포함: 지우지 않는다 (docs/testing.md)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminAuditIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserPort users;
    @Autowired private AccessTokenPort tokens;
    @Autowired private AdminAuditUseCase audits;
    @Autowired private NamedParameterJdbcTemplate jdbc;

    private User admin;
    private User member;

    @BeforeEach
    void setUp() {
        admin = users.save(User.createAdmin("boss@example.com", "운영자"));
        member = users.save(User.createSocial("jiwoo@example.com", "지우"));
    }

    private String bearer(User user) {
        return "Bearer " + tokens.issue(user.getId(), user.getRole());
    }

    private ResultActions logs(String query) throws Exception {
        return mvc.perform(get("/api/v1/admin/audit-logs" + query).header("Authorization", bearer(admin)));
    }

    private ResultActions suspend(User target) throws Exception {
        return mvc.perform(put("/api/v1/admin/members/" + target.getId() + "/suspension").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"releaseOn\":null,\"reason\":\"욕설\"}"));
    }

    @Test
    void 관리자가_아니면_403이고_토큰이_없으면_401() throws Exception {
        mvc.perform(get("/api/v1/admin/audit-logs").header("Authorization", bearer(member))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/audit-logs")).andExpect(status().isUnauthorized());
    }

    @Test
    void 조치를_최신순으로_남기고_조치한_관리자_대상_사유_요약을_보인다() throws Exception {
        suspend(member).andExpect(status().isOk());
        mvc.perform(post("/api/v1/notices").header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"점검 안내\",\"content\":\"12월 10일 점검해요.\"}")).andExpect(status().isCreated());

        logs("").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCount").value(2))
                .andExpect(jsonPath("$.data.items[0].action").value("NOTICE_CREATE"))
                .andExpect(jsonPath("$.data.items[0].target").value("점검 안내"))
                .andExpect(jsonPath("$.data.items[1].action").value("MEMBER_SUSPEND"))
                .andExpect(jsonPath("$.data.items[1].actorId").value(admin.getId().toString()))
                .andExpect(jsonPath("$.data.items[1].actor").value("운영자"))
                .andExpect(jsonPath("$.data.items[1].targetId").value(member.getId().toString()))
                .andExpect(jsonPath("$.data.items[1].target").value("지우"))
                .andExpect(jsonPath("$.data.items[1].reason").value("욕설"))
                .andExpect(jsonPath("$.data.items[1].detail").value("영구"));
    }

    @Test
    void 문제은행_조치도_남긴다() throws Exception {
        mvc.perform(post("/api/v1/admin/questions").header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"major":"PERSONALITY","content":"관리자 이력을 검증하는 관리자 질문입니다.",
                        "modelAnswer":"수동 답안을 유지합니다.","keywords":[]}
                        """)).andExpect(status().isCreated());

        logs("?action=QUESTION_CREATE").andExpect(jsonPath("$.data.totalCount").value(1))
                .andExpect(jsonPath("$.data.items[0].target").value("관리자 이력을 검증하는 관리자 질문입니다."));
    }

    @Test
    void 실패한_조치는_남기지_않는다() throws Exception {
        suspend(admin).andExpect(status().isConflict());

        logs("").andExpect(jsonPath("$.data.totalCount").value(0));
    }

    @Test
    void 관리자와_조치로_거르고_잘못된_조건은_400이다() throws Exception {
        suspend(member).andExpect(status().isOk());
        mvc.perform(post("/api/v1/admin/admins").header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"boss@example.com\"}")).andExpect(status().isConflict());

        logs("?action=MEMBER_SUSPEND&actorId=" + admin.getId()).andExpect(jsonPath("$.data.totalCount").value(1));
        logs("?action=ADMIN_GRANT").andExpect(jsonPath("$.data.totalCount").value(0));
        logs("?actorId=" + member.getId()).andExpect(jsonPath("$.data.totalCount").value(0));
        logs("?action=UNKNOWN").andExpect(status().isBadRequest());
        logs("?from=2026-12-10&to=2026-12-01").andExpect(status().isBadRequest());
    }

    @Test
    void 일년이_지난_이력만_지운다() throws Exception {
        Instant now = Instant.now();
        for (Duration age : new Duration[] {Duration.ofDays(366), Duration.ofDays(364)}) {
            jdbc.update("insert into admin_audit_logs (occurred_at, actor_id, action) values (:at, :actor, 'NOTICE_DELETE')",
                    Map.of("at", Timestamp.from(now.minus(age)), "actor", admin.getId()));
        }

        assertThat(audits.purgeExpired()).isGreaterThanOrEqualTo(1);

        logs("").andExpect(jsonPath("$.data.totalCount").value(1));
    }

    @Test
    void 개인정보_목록을_보면_남기고_10분_안에_다시_보면_남기지_않는다() throws Exception {
        mvc.perform(get("/api/v1/admin/members").header("Authorization", bearer(admin))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/members").header("Authorization", bearer(admin))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/questions?keyword=Q-0001").header("Authorization", bearer(admin))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/usage").header("Authorization", bearer(admin))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/members").header("Authorization", bearer(member))).andExpect(status().isForbidden());

        logs("").andExpect(jsonPath("$.data.totalCount").value(2))
                .andExpect(jsonPath("$.data.items[0].action").value("QUESTION_LIST_VIEW"))
                .andExpect(jsonPath("$.data.items[0].detail").value("keyword=Q-0001"))
                .andExpect(jsonPath("$.data.items[1].action").value("MEMBER_LIST_VIEW"))
                .andExpect(jsonPath("$.data.items[1].actorId").value(admin.getId().toString()));
    }

    @Test
    void 쪽만_넘기면_한_번만_남기고_검색_조건이_바뀌면_10분_안에도_다시_남긴다() throws Exception {
        mvc.perform(get("/api/v1/admin/questions?keyword=Q-0001").header("Authorization", bearer(admin))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/questions?keyword=Q-0001&page=2").header("Authorization", bearer(admin)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/questions?keyword=Q-0002").header("Authorization", bearer(admin))).andExpect(status().isOk());

        logs("").andExpect(jsonPath("$.data.totalCount").value(2))
                .andExpect(jsonPath("$.data.items[0].detail").value("keyword=Q-0002"))
                .andExpect(jsonPath("$.data.items[1].detail").value("keyword=Q-0001"));
    }
}
