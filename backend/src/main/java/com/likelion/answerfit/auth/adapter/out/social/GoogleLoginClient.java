package com.likelion.answerfit.auth.adapter.out.social;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.likelion.answerfit.auth.domain.model.SocialUserInfo;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.domain.model.SocialProvider;

/** https://developers.google.com/identity/protocols/oauth2/web-server */
@Component
public class GoogleLoginClient extends AbstractSocialLoginClient {

    static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    /** OpenID Connect 회원 정보. sub가 구글 회원번호다 */
    static final String USER_URL = "https://openidconnect.googleapis.com/v1/userinfo";

    @Autowired
    public GoogleLoginClient(
            @Value("${answerfit.google.client-id:}") String clientId,
            @Value("${answerfit.google.client-secret:}") String clientSecret) {
        this(timeoutRestClient(), clientId, clientSecret);
    }

    GoogleLoginClient(RestClient.Builder builder, String clientId, String clientSecret) {
        super(builder, clientId, clientSecret);
    }

    @Override
    public SocialProvider provider() {
        return SocialProvider.GOOGLE;
    }

    @Override
    protected SocialUserInfo requestUserInfo(String authorizationCode, String redirectUri) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("redirect_uri", redirectUri);
        form.add("code", authorizationCode);
        String accessToken = requestAccessToken(TOKEN_URL, form);

        UserBody user = getWithAccessToken(USER_URL, accessToken).body(UserBody.class);
        if (user == null || user.sub() == null || user.sub().isBlank()) {
            throw failure(ErrorCode.SOCIAL_AUTH_FAILED);
        }
        return new SocialUserInfo(user.sub(), user.email(), Boolean.TRUE.equals(user.emailVerified()), user.name());
    }

    record UserBody(String sub, String email, @JsonProperty("email_verified") Boolean emailVerified, String name) {
    }
}
