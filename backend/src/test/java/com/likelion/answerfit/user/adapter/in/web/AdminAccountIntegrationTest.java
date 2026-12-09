package com.likelion.answerfit.user.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.auth.application.port.out.AccessTokenPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.KoreanDate;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.User;

// 권한 확인 테스트 포함: 지우지 않는다 (docs/testing.md)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminAccountIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserPort users;
    @Autowired private AccessTokenPort tokens;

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

    private ResultActions grant(User by, String email) throws Exception {
        return mvc.perform(post("/api/v1/admin/admins").header("Authorization", bearer(by))
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + email + "\"}"));
    }

    private ResultActions revoke(User by, User target) throws Exception {
        return mvc.perform(delete("/api/v1/admin/admins/" + target.getId()).header("Authorization", bearer(by)));
    }

    @Test
    void 관리자가_아니면_403이고_토큰이_없으면_401() throws Exception {
        mvc.perform(get("/api/v1/admin/admins").header("Authorization", bearer(member))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/admins")).andExpect(status().isUnauthorized());
        grant(member, "jiwoo@example.com").andExpect(status().isForbidden());
    }

    @Test
    void 지정하면_목록에_지정일과_지정한_관리자가_보이고_역할은_DB에서_바로_반영된다() throws Exception {
        grant(admin, "JIWOO@example.com").andExpect(status().isOk());

        mvc.perform(get("/api/v1/admin/admins").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].id").value(admin.getId().toString()))
                .andExpect(jsonPath("$.data[0].grantedOn").isEmpty())
                .andExpect(jsonPath("$.data[0].self").value(true))
                .andExpect(jsonPath("$.data[1].email").value("jiwoo@example.com"))
                .andExpect(jsonPath("$.data[1].grantedOn").value(KoreanDate.today().toString()))
                .andExpect(jsonPath("$.data[1].grantedBy").value("운영자"))
                .andExpect(jsonPath("$.data[1].self").value(false));
        // 토큰은 일반 회원일 때 받았어도 관리자 API는 DB의 역할을 본다
        mvc.perform(get("/api/v1/admin/admins").header("Authorization", bearer(member))).andExpect(status().isOk());
    }

    @Test
    void 해제하면_가지고_있던_관리자_토큰으로도_바로_막힌다() throws Exception {
        grant(admin, "jiwoo@example.com").andExpect(status().isOk());
        User promoted = users.findActiveById(member.getId()).orElseThrow();
        String adminToken = bearer(promoted);

        revoke(admin, promoted).andExpect(status().isOk());

        mvc.perform(get("/api/v1/admin/admins").header("Authorization", adminToken)).andExpect(status().isForbidden());
    }

    @Test
    void 예전에_읽은_회원을_저장해도_바뀐_역할을_되돌리지_않는다() throws Exception {
        User stale = users.findActiveById(member.getId()).orElseThrow();
        grant(admin, "jiwoo@example.com").andExpect(status().isOk());

        stale.changeNickname("지우2");
        users.save(stale);

        assertThat(users.findActiveById(member.getId()).orElseThrow().getRole()).isEqualTo(Role.ADMIN);
    }

    @Test
    void 자기_자신_이미_관리자_관리자_아님_없는_회원_빈_이메일은_거절한다() throws Exception {
        revoke(admin, admin).andExpect(status().isConflict()).andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-117"));
        grant(admin, "boss@example.com").andExpect(status().isConflict()).andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-118"));
        revoke(admin, member).andExpect(status().isConflict()).andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-119"));
        grant(admin, "nobody@example.com").andExpect(status().isNotFound());
        grant(admin, " ").andExpect(status().isBadRequest());
        mvc.perform(delete("/api/v1/admin/admins/abc").header("Authorization", bearer(admin))).andExpect(status().isNotFound());
    }

    @Test
    void 이용_정지된_회원은_지정할_수_없다() throws Exception {
        mvc.perform(put("/api/v1/admin/members/" + member.getId() + "/suspension").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"releaseOn\":null,\"reason\":\"욕설\"}"))
                .andExpect(status().isOk());

        grant(admin, "jiwoo@example.com").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-115"));
    }
}
