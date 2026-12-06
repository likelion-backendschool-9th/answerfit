package com.likelion.answerfit.auth.adapter.in.web;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.likelion.answerfit.auth.adapter.out.token.JwtConfig;
import com.likelion.answerfit.auth.application.port.in.LocalLoginUseCase;
import com.likelion.answerfit.auth.application.port.in.SocialLoginCommand;
import com.likelion.answerfit.auth.application.port.in.SocialLoginUseCase;
import com.likelion.answerfit.global.config.SecurityConfig;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.auth.adapter.in.security.ActiveMemberJwtAuthenticationConverter;
import com.likelion.answerfit.question.auth.QuestionJwtAuthenticationConverter;
import com.likelion.answerfit.user.adapter.in.web.MemberController;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;
import com.likelion.answerfit.user.application.port.in.RecordMemberActivity;
import com.likelion.answerfit.user.application.port.in.MemberView;
import com.likelion.answerfit.user.application.port.in.UsageUseCase;
import com.likelion.answerfit.user.application.port.in.WithdrawUseCase;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.SocialProvider;
import com.likelion.answerfit.user.domain.model.UserStatus;

// 권한 확인 테스트: 지우지 않는다 (docs/testing.md)
@WebMvcTest({AuthController.class, MemberController.class})
@Import({SecurityConfig.class, JwtConfig.class})
class AuthApiTest {

    private static final String BODY = "{\"code\":\"code\",\"redirectUri\":\"http://localhost:3000/auth/kakao/callback\"}";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private SocialLoginUseCase socialLoginUseCase;

    @MockitoBean
    private LocalLoginUseCase localLoginUseCase;

    @MockitoBean
    private MemberUseCase memberUseCase;

    @MockitoBean
    private RecordMemberActivity recordMemberActivity;

    @MockitoBean
    private WithdrawUseCase withdrawUseCase;

    @MockitoBean
    private UsageUseCase usageUseCase;

    @MockitoBean
    private QuestionJwtAuthenticationConverter questionJwtAuthenticationConverter;


    @MockitoBean

    private ActiveMemberJwtAuthenticationConverter activeMemberJwtAuthenticationConverter;

    @Test
    void 카카오_로그인은_토큰_없이_부를_수_있다() throws Exception {
        when(socialLoginUseCase.loginOrSignUp(new SocialLoginCommand(SocialProvider.KAKAO, "code", "http://localhost:3000/auth/kakao/callback"))).thenReturn("token");

        mvc.perform(post("/api/v1/auth/social/kakao").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.accessToken").value("token"))
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void 거절은_ApiResponse_실패_형식으로_답한다() throws Exception {
        when(socialLoginUseCase.loginOrSignUp(new SocialLoginCommand(SocialProvider.KAKAO, "code", "http://localhost:3000/auth/kakao/callback")))
                .thenThrow(new CustomException(ErrorCode.EMAIL_ALREADY_REGISTERED));

        mvc.perform(post("/api/v1/auth/social/kakao").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.errorCode").value(ErrorCode.EMAIL_ALREADY_REGISTERED.getCode()))
                .andExpect(jsonPath("$.error.detail").value(ErrorCode.EMAIL_ALREADY_REGISTERED.getMessage()));
    }

    @Test
    void 정지_사유처럼_바꾼_문장은_detail로_나간다() throws Exception {
        when(socialLoginUseCase.loginOrSignUp(new SocialLoginCommand(SocialProvider.KAKAO, "code", "http://localhost:3000/auth/kakao/callback")))
                .thenThrow(new CustomException(ErrorCode.SUSPENDED, "이용이 정지된 계정이에요. 사유: 반복 등록"));

        mvc.perform(post("/api/v1/auth/social/kakao").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.errorCode").value(ErrorCode.SUSPENDED.getCode()))
                .andExpect(jsonPath("$.error.detail").value("이용이 정지된 계정이에요. 사유: 반복 등록"));
    }

    @Test
    void 인가_코드가_없으면_400() throws Exception {
        mvc.perform(post("/api/v1/auth/social/kakao").contentType(MediaType.APPLICATION_JSON).content("{\"redirectUri\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.errorCode").value(ErrorCode.INVALID_INPUT.getCode()));
    }

    @Test
    void 구글과_GitHub_로그인도_토큰_없이_부를_수_있다() throws Exception {
        when(socialLoginUseCase.loginOrSignUp(new SocialLoginCommand(SocialProvider.GOOGLE, "code", "http://localhost:3000/auth/kakao/callback"))).thenReturn("google-token");
        when(socialLoginUseCase.loginOrSignUp(new SocialLoginCommand(SocialProvider.GITHUB, "code", "http://localhost:3000/auth/kakao/callback"))).thenReturn("github-token");

        mvc.perform(post("/api/v1/auth/social/google").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").value("google-token"));
        mvc.perform(post("/api/v1/auth/social/github").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").value("github-token"));
    }

    @Test
    void 모르는_제공자는_404() throws Exception {
        mvc.perform(post("/api/v1/auth/social/naver").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.errorCode").value(ErrorCode.API_NOT_FOUND.getCode()));
    }

    @Test
    void 깨진_JSON은_INVALID_INPUT() throws Exception {
        mvc.perform(post("/api/v1/auth/social/kakao").contentType(MediaType.APPLICATION_JSON).content("{bad"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.errorCode").value(ErrorCode.INVALID_INPUT.getCode()));
    }

    @Test
    void 토큰이_없거나_틀리면_내_정보는_401() throws Exception {
        mvc.perform(get("/api/v1/members/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.errorCode").value(ErrorCode.UNAUTHORIZED.getCode()));
        mvc.perform(get("/api/v1/members/me").header("Authorization", "Bearer forged"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.errorCode").value(ErrorCode.UNAUTHORIZED.getCode()));
    }

    @Test
    void 로그인한_회원은_자기_정보를_받는다() throws Exception {
        when(memberUseCase.getMe(7L)).thenReturn(new MemberView(7L, "jiwoo@kakao.com", "지우", Role.USER, UserStatus.ACTIVE, null, null, null));

        mvc.perform(get("/api/v1/members/me").with(jwt().jwt(token -> token.subject("7"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value("jiwoo@kakao.com"))
                .andExpect(jsonPath("$.data.nickname").value("지우"))
                .andExpect(jsonPath("$.data.role").value("member"));
    }

    @Test
    void 탈퇴한_회원의_토큰은_401() throws Exception {
        when(memberUseCase.getMe(7L)).thenThrow(new CustomException(ErrorCode.UNAUTHORIZED));

        mvc.perform(get("/api/v1/members/me").with(jwt().jwt(token -> token.subject("7"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.errorCode").value(ErrorCode.UNAUTHORIZED.getCode()));
    }

    @Test
    void 이메일_로그인은_토큰_없이_부를_수_있고_실패는_401_실패_형식이다() throws Exception {
        when(localLoginUseCase.login("jiwoo@example.com", "password1")).thenReturn("token");
        when(localLoginUseCase.login("jiwoo@example.com", "wrong1234")).thenThrow(new CustomException(ErrorCode.LOGIN_FAILED));

        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"jiwoo@example.com\",\"password\":\"password1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").value("token"));
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"jiwoo@example.com\",\"password\":\"wrong1234\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.errorCode").value(ErrorCode.LOGIN_FAILED.getCode()));
    }

    @Test
    void 로그인한_회원은_탈퇴할_수_있다() throws Exception {
        mvc.perform(delete("/api/v1/members/me").with(jwt().jwt(token -> token.subject("7"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
        verify(withdrawUseCase).withdraw(7L);
    }

    @Test
    void 토큰이_없으면_탈퇴할_수_없다() throws Exception {
        mvc.perform(delete("/api/v1/members/me"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(withdrawUseCase);
    }
}
