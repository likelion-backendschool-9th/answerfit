package com.likelion.answerfit.auth.adapter.in.web;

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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.likelion.answerfit.user.application.port.out.PasswordHashPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.User;

// 권한 확인 테스트 포함: 지우지 않는다 (docs/testing.md)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LocalLoginIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserPort users;
    @Autowired private PasswordHashPort passwords;

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
    }

    @Test
    void 이메일로_가입한_회원은_토큰_없이_로그인하고_받은_토큰으로_내_정보를_본다() throws Exception {
        users.save(User.createLocal("jiwoo@example.com", passwords.hash("password1"), "지우"));

        String body = login(" Jiwoo@Example.com ", "password1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.accessToken").isString())
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(body, "$.data.accessToken");

        mvc.perform(get("/api/v1/members/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value("jiwoo@example.com"));
    }

    @Test
    void 틀린_비밀번호_없는_이메일_소셜_전용_회원은_같은_401이다() throws Exception {
        users.save(User.createLocal("jiwoo@example.com", passwords.hash("password1"), "지우"));
        users.save(User.createSocial("social@kakao.com", "소셜"));

        for (String[] attempt : new String[][] {
                {"jiwoo@example.com", "password2"}, {"nobody@example.com", "password1"}, {"social@kakao.com", "password1"}}) {
            login(attempt[0], attempt[1])
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-101"));
        }
    }

    @Test
    void 탈퇴_회원은_로그인할_수_없고_정지_회원은_사유와_함께_403이다() throws Exception {
        User suspended = users.save(User.createLocal("stop@example.com", passwords.hash("password1"), "정지"));
        suspended.suspend("반복 등록");
        users.save(suspended);
        User withdrawn = users.save(User.createLocal("gone@example.com", passwords.hash("password1"), "탈퇴"));
        withdrawn.delete();
        users.save(withdrawn);

        login("stop@example.com", "password1")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-110"))
                .andExpect(jsonPath("$.error.detail").value("이용이 정지된 계정이에요. 사유: 반복 등록"));
        login("gone@example.com", "password1").andExpect(status().isUnauthorized());
    }

    @Test
    void 이메일이나_비밀번호가_비면_400() throws Exception {
        login("", "password1").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-GLOBAL-101"));
    }
}
