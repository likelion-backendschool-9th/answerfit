package com.likelion.answerfit.auth.adapter.in.security;

import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.auth.application.port.out.AccessTokenPort;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.User;

/** 토큰의 회원 확인(탈퇴)과 정지 확인이 회원을 한 번만 읽는다 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MemberLookupIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserPort users;
    @Autowired private AccessTokenPort tokens;
    @MockitoSpyBean private MemberUseCase memberUseCase;

    @Test
    void 인증된_요청은_회원을_한_번만_조회한다() throws Exception {
        User member = users.save(User.createSocial("jiwoo@kakao.com", "지우"));
        String bearer = "Bearer " + tokens.issue(member.getId(), member.getRole());
        clearInvocations(memberUseCase);

        mvc.perform(get("/api/v1/experiences").header("Authorization", bearer)).andExpect(status().isOk());

        verify(memberUseCase, times(1)).findActiveMember(member.getId());
    }
}
