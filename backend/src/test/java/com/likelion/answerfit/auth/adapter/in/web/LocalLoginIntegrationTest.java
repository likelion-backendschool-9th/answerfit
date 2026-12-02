package com.likelion.answerfit.auth.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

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
        withdrawn.withdraw();
        users.save(withdrawn);

        login("stop@example.com", "password1")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-110"))
                .andExpect(jsonPath("$.error.detail").value("이용이 정지된 계정이에요. 기간은 영구예요. 사유: 반복 등록"));
        login("gone@example.com", "password1").andExpect(status().isUnauthorized());
    }

    @Test
    void 비밀번호는_UTF_8_72바이트까지_인증하고_73바이트는_앞부분이_같아도_401이다() throws Exception {
        // BCrypt는 72바이트까지만 쓴다. 뒤를 잘라 비교하는 구현이면 73바이트가 통과하고, 예외를 던지는 구현이면 500이 된다
        String english = "a1" + "b".repeat(70);
        String korean = "가".repeat(24);
        assertThat(english.getBytes(StandardCharsets.UTF_8)).hasSize(72);
        assertThat(korean.getBytes(StandardCharsets.UTF_8)).hasSize(72);
        users.save(User.createLocal("english@example.com", passwords.hash(english), "영문"));
        users.save(User.createLocal("korean@example.com", passwords.hash(korean), "한글"));

        login("english@example.com", english).andExpect(status().isOk());
        login("korean@example.com", korean).andExpect(status().isOk());
        login("english@example.com", english + "c")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-101"));
        login("korean@example.com", korean + "나")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-101"));
    }

    @Test
    void 이메일이나_비밀번호가_비면_400() throws Exception {
        login("", "password1").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-GLOBAL-101"));
    }
}
