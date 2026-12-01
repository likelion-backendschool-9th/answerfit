package com.likelion.answerfit.user.adapter.in.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import com.likelion.answerfit.user.domain.model.User;

// 권한 확인 테스트 포함: 지우지 않는다 (docs/testing.md)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DailyLimitIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserPort users;
    @Autowired private AccessTokenPort tokens;

    private User admin;
    private User member;

    @BeforeEach
    void setUp() {
        admin = users.save(User.createAdmin("boss@example.com", "운영자"));
        member = users.save(User.createSocial("jiwoo@kakao.com", "지우"));
    }

    private String bearer(User user) {
        return "Bearer " + tokens.issue(user.getId(), user.getRole());
    }

    private ResultActions changeLimit(User by, Long memberId, String limit) throws Exception {
        return mvc.perform(put("/api/v1/admin/members/" + memberId + "/daily-limit").header("Authorization", bearer(by))
                .contentType(MediaType.APPLICATION_JSON).content("{\"dailyLimit\":" + limit + "}"));
    }

    @Test
    void 따로_정하지_않으면_설정의_기본값_3회이고_오늘_본_면접은_아직_0회다() throws Exception {
        mvc.perform(get("/api/v1/members/me/usage").header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.dailyLimit").value(3))
                .andExpect(jsonPath("$.data.usedToday").value(0))
                .andExpect(jsonPath("$.data.remainingToday").value(3));
        mvc.perform(get("/api/v1/members/me/usage")).andExpect(status().isUnauthorized());
    }

    @Test
    void 관리자가_회원별_한도를_정하고_비우면_기본값으로_돌아간다() throws Exception {
        changeLimit(admin, member.getId(), "5").andExpect(status().isOk());

        mvc.perform(get("/api/v1/members/me/usage").header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.data.dailyLimit").value(5))
                .andExpect(jsonPath("$.data.remainingToday").value(5));
        mvc.perform(get("/api/v1/admin/members").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.data[1].dailyLimit").value(5))
                .andExpect(jsonPath("$.data[1].customDailyLimit").value(true))
                .andExpect(jsonPath("$.data[0].dailyLimit").value(3))
                .andExpect(jsonPath("$.data[0].customDailyLimit").value(false));

        changeLimit(admin, member.getId(), "0").andExpect(status().isOk());
        mvc.perform(get("/api/v1/members/me/usage").header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.data.remainingToday").value(0));

        changeLimit(admin, member.getId(), "null").andExpect(status().isOk());
        mvc.perform(get("/api/v1/members/me/usage").header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.data.dailyLimit").value(3));
    }

    @Test
    void 범위_밖_없는_회원_일반_회원의_요청은_거절한다() throws Exception {
        changeLimit(admin, member.getId(), "21").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-GLOBAL-101"));
        changeLimit(admin, member.getId(), "-1").andExpect(status().isBadRequest());
        changeLimit(admin, 987654321L, "5").andExpect(status().isNotFound());
        changeLimit(member, member.getId(), "20").andExpect(status().isForbidden());
    }
}
