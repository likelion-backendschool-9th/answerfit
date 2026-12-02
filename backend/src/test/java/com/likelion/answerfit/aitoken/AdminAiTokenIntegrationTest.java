package com.likelion.answerfit.aitoken;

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
class AdminAiTokenIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserPort users;
    @Autowired private AccessTokenPort tokens;

    private String admin;
    private String member;

    @BeforeEach
    void setUp() {
        var boss = users.save(User.createAdmin("boss@example.com", "운영자"));
        var someone = users.save(User.createSocial("jiwoo@kakao.com", "지우"));
        admin = "Bearer " + tokens.issue(boss.getId(), boss.getRole());
        member = "Bearer " + tokens.issue(someone.getId(), someone.getRole());
    }

    private ResultActions budget(String by, String provider, String body) throws Exception {
        return mvc.perform(put("/api/v1/admin/ai-tokens/" + provider + "/budget").header("Authorization", by)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void 관리자는_제공자별_카드와_월_예산을_보고_바꾼다() throws Exception {
        budget(admin, "anthropic", "{\"monthlyBudgetUsd\":50.25}").andExpect(status().isOk());

        mvc.perform(get("/api/v1/admin/ai-tokens?range=week").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.range").value("week"))
                .andExpect(jsonPath("$.data.providers[0].label").value("Claude"))
                .andExpect(jsonPath("$.data.providers[0].budgetUsd").value(50.25))
                .andExpect(jsonPath("$.data.providers[0].connected").value(false))
                .andExpect(jsonPath("$.data.providers[0].remainingUsd").isEmpty())
                .andExpect(jsonPath("$.data.providers[1].label").value("GPT"))
                .andExpect(jsonPath("$.data.providers[1].budgetUsd").isEmpty());

        budget(admin, "anthropic", "{\"monthlyBudgetUsd\":null}").andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/ai-tokens").header("Authorization", admin))
                .andExpect(jsonPath("$.data.range").value("day"))
                .andExpect(jsonPath("$.data.providers[0].budgetUsd").isEmpty());
    }

    @Test
    void 잘못된_값과_일반_회원은_거절한다() throws Exception {
        mvc.perform(get("/api/v1/admin/ai-tokens?range=year").header("Authorization", admin))
                .andExpect(status().isBadRequest());
        budget(admin, "openai", "{\"monthlyBudgetUsd\":-1}").andExpect(status().isBadRequest());
        budget(admin, "gemini", "{\"monthlyBudgetUsd\":1}").andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/admin/ai-tokens").header("Authorization", member)).andExpect(status().isForbidden());
        budget(member, "openai", "{\"monthlyBudgetUsd\":1}").andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/ai-tokens")).andExpect(status().isUnauthorized());
    }
}
