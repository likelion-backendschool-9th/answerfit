package com.likelion.answerfit.auth.adapter.in.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

// 권한 확인 테스트 포함: 지우지 않는다 (docs/testing.md)
/** 임시 관리자 로그인(#69)을 지웠다. 옛 설정을 켜 두어도 토큰 없이 관리자 토큰을 받는 주소가 없다 */
@SpringBootTest(properties = "answerfit.dev-admin.enabled=true")
@AutoConfigureMockMvc
class RemovedDevAdminLoginIntegrationTest {

    @Autowired private MockMvc mvc;

    @Test
    void 임시_관리자_로그인_주소는_없다() throws Exception {
        mvc.perform(post("/api/v1/auth/dev/admin")).andExpect(status().isNotFound());
    }
}
