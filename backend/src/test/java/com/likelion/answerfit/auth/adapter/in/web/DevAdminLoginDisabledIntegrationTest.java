package com.likelion.answerfit.auth.adapter.in.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/** 운영 배포 전 삭제 (#69): 설정이 꺼져 있으면 임시 관리자 로그인 주소가 없다. 각자의 .env 값과 상관없이 끈 상태로 본다 */
@SpringBootTest(properties = "answerfit.dev-admin.enabled=false")
@AutoConfigureMockMvc
class DevAdminLoginDisabledIntegrationTest {

    @Autowired private MockMvc mvc;

    @Test
    void 설정이_꺼져_있으면_관리자_토큰을_주지_않는다() throws Exception {
        mvc.perform(post("/api/v1/auth/dev/admin")).andExpect(status().isNotFound());
    }
}
