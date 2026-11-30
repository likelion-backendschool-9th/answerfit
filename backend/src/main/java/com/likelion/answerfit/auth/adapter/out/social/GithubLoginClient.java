package com.likelion.answerfit.auth.adapter.out.social;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import com.likelion.answerfit.auth.domain.model.SocialUserInfo;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.domain.model.SocialProvider;

/** https://docs.github.com/ko/apps/oauth-apps/building-oauth-apps/authorizing-oauth-apps */
@Component
public class GithubLoginClient extends AbstractSocialLoginClient {

    static final String TOKEN_URL = "https://github.com/login/oauth/access_token";
    static final String USER_URL = "https://api.github.com/user";
    /** 회원이 이메일을 비공개로 두면 /user의 email이 비어 있다. user:email 권한으로 여기서 받는다 */
    static final String EMAILS_URL = "https://api.github.com/user/emails";

    @Autowired
    public GithubLoginClient(
            @Value("${answerfit.github.client-id:}") String clientId,
            @Value("${answerfit.github.client-secret:}") String clientSecret) {
        this(timeoutRestClient(), clientId, clientSecret);
    }

    GithubLoginClient(RestClient.Builder builder, String clientId, String clientSecret) {
        // GitHub API는 User-Agent가 없으면 거절한다
        super(builder
                .defaultHeader("User-Agent", "AnswerFit")
                .defaultHeader("Accept", "application/vnd.github+json")
                .defaultHeader("X-GitHub-Api-Version", "2022-11-28"),
                clientId, clientSecret);
    }

    @Override
    public SocialProvider provider() {
        return SocialProvider.GITHUB;
    }

    @Override
    protected SocialUserInfo requestUserInfo(String authorizationCode, String redirectUri) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("redirect_uri", redirectUri);
        form.add("code", authorizationCode);
        String accessToken = requestAccessToken(TOKEN_URL, form);

        UserBody user = getWithAccessToken(USER_URL, accessToken).body(UserBody.class);
        if (user == null || user.id() == null) {
            throw failure(ErrorCode.SOCIAL_AUTH_FAILED);
        }
        List<EmailBody> emails = getWithAccessToken(EMAILS_URL, accessToken)
                .body(new ParameterizedTypeReference<List<EmailBody>>() {});
        EmailBody primary = emails == null ? null : emails.stream()
                .filter(email -> Boolean.TRUE.equals(email.primary()))
                .findFirst()
                .orElse(null);
        // 대표 이메일만 쓴다. 인증되지 않았으면 서비스가 가입을 막는다
        String email = primary == null ? null : primary.email();
        boolean verified = primary != null && Boolean.TRUE.equals(primary.verified());
        return new SocialUserInfo(String.valueOf(user.id()), email, verified, user.login());
    }

    record UserBody(Long id, String login) {
    }

    record EmailBody(String email, Boolean primary, Boolean verified) {
    }
}
