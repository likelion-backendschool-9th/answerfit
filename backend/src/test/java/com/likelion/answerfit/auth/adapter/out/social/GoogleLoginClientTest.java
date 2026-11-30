package com.likelion.answerfit.auth.adapter.out.social;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withUnauthorizedRequest;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

import com.likelion.answerfit.auth.domain.model.SocialUserInfo;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;

class GoogleLoginClientTest {

    private static final String REDIRECT = "http://localhost:3000/auth/google/callback";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final GoogleLoginClient client = new GoogleLoginClient(builder, "google-id", "google-secret");

    private static ErrorCode codeOf(Throwable e) {
        return ((CustomException) e).getErrorCode();
    }

    private void tokenOk() {
        LinkedMultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("client_id", "google-id");
        form.add("client_secret", "google-secret");
        form.add("redirect_uri", REDIRECT);
        form.add("code", "code");
        server.expect(requestTo(GoogleLoginClient.TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().formData(form))
                .andRespond(withSuccess("{\"access_token\":\"google-token\",\"expires_in\":3599,\"token_type\":\"Bearer\"}", MediaType.APPLICATION_JSON));
    }

    @Test
    void 인가_코드를_토큰으로_바꾸고_회원_정보를_읽는다() {
        tokenOk();
        server.expect(requestTo(GoogleLoginClient.USER_URL))
                .andExpect(header("Authorization", "Bearer google-token"))
                .andRespond(withSuccess("""
                        {"sub":"108204268033311374519","email":"jiwoo@gmail.com","email_verified":true,
                         "name":"지우","picture":"https://lh3.googleusercontent.com/a/x"}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.fetchUserInfo("code", REDIRECT))
                .isEqualTo(new SocialUserInfo("108204268033311374519", "jiwoo@gmail.com", true, "지우"));
        server.verify();
    }

    @Test
    void 인증_여부가_없으면_인증되지_않은_이메일로_본다() {
        tokenOk();
        server.expect(requestTo(GoogleLoginClient.USER_URL))
                .andRespond(withSuccess("{\"sub\":\"1\",\"email\":\"jiwoo@gmail.com\"}", MediaType.APPLICATION_JSON));

        assertThat(client.fetchUserInfo("code", REDIRECT)).isEqualTo(new SocialUserInfo("1", "jiwoo@gmail.com", false, null));
    }

    @Test
    void 구글이_인가_코드를_거절하면_SOCIAL_AUTH_FAILED() {
        server.expect(requestTo(GoogleLoginClient.TOKEN_URL))
                .andRespond(withBadRequest().body("{\"error\":\"invalid_grant\"}").contentType(MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.fetchUserInfo("code", REDIRECT))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.SOCIAL_AUTH_FAILED))
                .hasMessage("구글 인증에 실패했어요. 다시 시도해 주세요.");
    }

    @Test
    void 회원_정보_API가_토큰을_거절하면_SOCIAL_AUTH_FAILED() {
        tokenOk();
        server.expect(requestTo(GoogleLoginClient.USER_URL)).andRespond(withUnauthorizedRequest());

        assertThatThrownBy(() -> client.fetchUserInfo("code", REDIRECT))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.SOCIAL_AUTH_FAILED));
    }

    @Test
    void 구글_5xx는_SOCIAL_UNAVAILABLE() {
        server.expect(requestTo(GoogleLoginClient.TOKEN_URL)).andRespond(withServerError());

        assertThatThrownBy(() -> client.fetchUserInfo("code", REDIRECT))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.SOCIAL_UNAVAILABLE))
                .hasMessage("구글 서버와 연결하지 못했어요. 잠시 뒤 다시 시도해 주세요.");
    }

    @Test
    void 키가_없으면_구글을_부르지_않고_SOCIAL_NOT_CONFIGURED() {
        GoogleLoginClient unconfigured = new GoogleLoginClient(builder, "google-id", "");

        assertThatThrownBy(() -> unconfigured.fetchUserInfo("code", REDIRECT))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.SOCIAL_NOT_CONFIGURED))
                .hasMessage("구글 로그인이 아직 설정되지 않았어요.");
        server.verify();
    }
}
