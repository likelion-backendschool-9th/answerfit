package com.likelion.answerfit.auth.adapter.in.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.auth.application.port.out.AccessTokenPort;
import com.likelion.answerfit.user.application.port.in.WithdrawUseCase;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.User;

// 권한 확인 테스트: 지우지 않는다 (docs/testing.md)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class WithdrawnTokenIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserPort users;
    @Autowired private AccessTokenPort tokens;
    @Autowired private WithdrawUseCase withdrawUseCase;

    @Test
    void 탈퇴하면_전에_받은_토큰으로_경험_API와_내_정보를_쓸_수_없다() throws Exception {
        User member = users.save(User.createSocial("jiwoo@kakao.com", "지우"));
        String bearer = "Bearer " + tokens.issue(member.getId(), member.getRole());

        mvc.perform(get("/api/v1/experiences").header("Authorization", bearer)).andExpect(status().isOk());

        withdrawUseCase.withdraw(member.getId());

        mvc.perform(get("/api/v1/experiences").header("Authorization", bearer))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-SECURITY-101"));
        mvc.perform(post("/api/v1/experiences").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/members/me").header("Authorization", bearer)).andExpect(status().isUnauthorized());
    }

    @Test
    void 없는_회원의_토큰도_401이다() throws Exception {
        String bearer = "Bearer " + tokens.issue(987654321L, com.likelion.answerfit.user.domain.model.Role.USER);

        mvc.perform(get("/api/v1/experiences").header("Authorization", bearer)).andExpect(status().isUnauthorized());
    }
}
