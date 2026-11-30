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

class GithubLoginClientTest {

    private static final String REDIRECT = "http://localhost:3000/auth/github/callback";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final GithubLoginClient client = new GithubLoginClient(builder, "github-id", "github-secret");

    private static ErrorCode codeOf(Throwable e) {
        return ((CustomException) e).getErrorCode();
    }

    private void tokenOk() {
        LinkedMultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", "github-id");
        form.add("client_secret", "github-secret");
        form.add("redirect_uri", REDIRECT);
        form.add("code", "code");
        server.expect(requestTo(GithubLoginClient.TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Accept", MediaType.APPLICATION_JSON_VALUE))
                .andExpect(content().formData(form))
                .andRespond(withSuccess("{\"access_token\":\"gho_token\",\"scope\":\"read:user,user:email\",\"token_type\":\"bearer\"}", MediaType.APPLICATION_JSON));
    }

    private void userOk() {
        server.expect(requestTo(GithubLoginClient.USER_URL))
                .andExpect(header("Authorization", "Bearer gho_token"))
                .andExpect(header("User-Agent", "AnswerFit"))
                .andRespond(withSuccess("{\"id\":583231,\"login\":\"jiwoo\",\"name\":\"Jiwoo Kim\",\"email\":null}", MediaType.APPLICATION_JSON));
    }

    private void emails(String body) {
        server.expect(requestTo(GithubLoginClient.EMAILS_URL))
                .andExpect(header("Authorization", "Bearer gho_token"))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
    }

    @Test
    void 비공개_이메일도_대표_이메일_API에서_읽는다() {
        tokenOk();
        userOk();
        emails("""
                [{"email":"old@example.com","primary":false,"verified":true,"visibility":null},
                 {"email":"jiwoo@example.com","primary":true,"verified":true,"visibility":"private"}]
                """);

        assertThat(client.fetchUserInfo("code", REDIRECT)).isEqualTo(new SocialUserInfo("583231", "jiwoo@example.com", true, "jiwoo"));
        server.verify();
    }

    @Test
    void 대표_이메일이_인증되지_않았으면_다른_인증된_이메일을_쓰지_않는다() {
        tokenOk();
        userOk();
        emails("""
                [{"email":"old@example.com","primary":false,"verified":true},
                 {"email":"jiwoo@example.com","primary":true,"verified":false}]
                """);

        assertThat(client.fetchUserInfo("code", REDIRECT)).isEqualTo(new SocialUserInfo("583231", "jiwoo@example.com", false, "jiwoo"));
    }

    @Test
    void 이메일이_하나도_없으면_이메일_없이_돌려준다() {
        tokenOk();
        userOk();
        emails("[]");

        assertThat(client.fetchUserInfo("code", REDIRECT)).isEqualTo(new SocialUserInfo("583231", null, false, "jiwoo"));
    }

    @Test
    void 잘못된_코드에_200과_error로_답해도_SOCIAL_AUTH_FAILED() {
        server.expect(requestTo(GithubLoginClient.TOKEN_URL))
                .andRespond(withSuccess("{\"error\":\"bad_verification_code\",\"error_description\":\"The code passed is incorrect or expired.\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.fetchUserInfo("code", REDIRECT))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.SOCIAL_AUTH_FAILED))
                .hasMessage("GitHub 인증에 실패했어요. 다시 시도해 주세요.");
    }

    @Test
    void 이메일_API가_권한_없이_거절하면_SOCIAL_AUTH_FAILED() {
        tokenOk();
        userOk();
        server.expect(requestTo(GithubLoginClient.EMAILS_URL)).andRespond(withBadRequest());

        assertThatThrownBy(() -> client.fetchUserInfo("code", REDIRECT))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.SOCIAL_AUTH_FAILED));
    }

    @Test
    void GitHub_5xx는_SOCIAL_UNAVAILABLE() {
        tokenOk();
        server.expect(requestTo(GithubLoginClient.USER_URL)).andRespond(withServerError());

        assertThatThrownBy(() -> client.fetchUserInfo("code", REDIRECT))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.SOCIAL_UNAVAILABLE))
                .hasMessage("GitHub 서버와 연결하지 못했어요. 잠시 뒤 다시 시도해 주세요.");
    }

    @Test
    void 키가_없으면_GitHub을_부르지_않고_SOCIAL_NOT_CONFIGURED() {
        GithubLoginClient unconfigured = new GithubLoginClient(builder, "", "github-secret");

        assertThatThrownBy(() -> unconfigured.fetchUserInfo("code", REDIRECT))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.SOCIAL_NOT_CONFIGURED))
                .hasMessage("GitHub 로그인이 아직 설정되지 않았어요.");
        server.verify();
    }
}
