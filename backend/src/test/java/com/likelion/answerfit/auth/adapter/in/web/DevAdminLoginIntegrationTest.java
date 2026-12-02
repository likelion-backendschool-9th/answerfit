package com.likelion.answerfit.auth.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.User;

/** 운영 배포 전 삭제 (#69): 기능과 함께 지운다 */
@SpringBootTest(properties = "answerfit.dev-admin.enabled=true")
@AutoConfigureMockMvc
@Transactional
class DevAdminLoginIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserPort users;

    private String loginAsAdmin() throws Exception {
        String body = mvc.perform(post("/api/v1/auth/dev/admin"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.accessToken");
    }

    @Test
    void 토큰_없이_부르면_시연_관리자로_로그인하고_관리자_API를_쓸_수_있다() throws Exception {
        String bearer = "Bearer " + loginAsAdmin();

        mvc.perform(get("/api/v1/members/me").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value("admin@answerfit.local"))
                .andExpect(jsonPath("$.data.role").value("admin"));
        mvc.perform(get("/api/v1/admin/questions").header("Authorization", bearer)).andExpect(status().isOk());
    }

    @Test
    void 다시_눌러도_같은_계정이고_닉네임이_쓰이고_있으면_숫자를_붙인다() throws Exception {
        users.save(User.createSocial("other@example.com", "관리자"));

        loginAsAdmin();
        loginAsAdmin();

        User admin = users.findActiveByEmail("admin@answerfit.local").orElseThrow();
        assertThat(admin.getNickname()).isEqualTo("관리자2");
    }

    @Test
    void 같은_이메일의_일반_회원이_있으면_관리자로_올리지_않는다() throws Exception {
        users.save(User.createSocial("admin@answerfit.local", "가짜관리자"));

        mvc.perform(post("/api/v1/auth/dev/admin"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-109"));
    }
}
