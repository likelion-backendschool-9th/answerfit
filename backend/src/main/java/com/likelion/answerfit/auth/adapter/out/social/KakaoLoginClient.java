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

/** https://developers.kakao.com/docs/ko/kakaologin/rest-api */
@Component
public class KakaoLoginClient extends AbstractSocialLoginClient {

    static final String TOKEN_URL = "https://kauth.kakao.com/oauth/token";
    static final String USER_URL = "https://kapi.kakao.com/v2/user/me";

    @Autowired
    public KakaoLoginClient(
            @Value("${answerfit.kakao.client-id:}") String clientId,
            @Value("${answerfit.kakao.client-secret:}") String clientSecret) {
        this(timeoutRestClient(), clientId, clientSecret);
    }

    KakaoLoginClient(RestClient.Builder builder, String clientId, String clientSecret) {
        super(builder, clientId, clientSecret);
    }

    @Override
    public SocialProvider provider() {
        return SocialProvider.KAKAO;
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
        if (user == null || user.id() == null) {
            throw failure(ErrorCode.SOCIAL_AUTH_FAILED);
        }
        return user.toUserInfo();
    }

    record UserBody(Long id, @JsonProperty("kakao_account") Account account) {

        SocialUserInfo toUserInfo() {
            if (account == null) {
                return new SocialUserInfo(String.valueOf(id), null, false, null);
            }
            String nickname = account.profile() == null ? null : account.profile().nickname();
            return new SocialUserInfo(String.valueOf(id), account.email(), Boolean.TRUE.equals(account.emailVerified()), nickname);
        }
    }

    record Account(
            String email,
            @JsonProperty("is_email_verified") Boolean emailVerified,
            Profile profile) {
    }

    record Profile(String nickname) {
    }
}
