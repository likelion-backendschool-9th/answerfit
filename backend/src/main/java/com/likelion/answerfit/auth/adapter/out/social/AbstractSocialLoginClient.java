package com.likelion.answerfit.auth.adapter.out.social;

import java.time.Duration;

import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.likelion.answerfit.auth.application.port.out.SocialUserInfoPort;
import com.likelion.answerfit.auth.domain.model.SocialUserInfo;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;

/** 제공자마다 같은 부분: 키 확인, 시간 제한, 토큰 교환, 실패를 우리 ErrorCode로 바꾸기 */
abstract class AbstractSocialLoginClient implements SocialUserInfoPort {

    /** 제공자가 응답하지 않아도 요청이 끝없이 기다리지 않게 한다 */
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    protected final RestClient restClient;
    protected final String clientId;
    protected final String clientSecret;

    protected AbstractSocialLoginClient(RestClient.Builder builder, String clientId, String clientSecret) {
        this.restClient = builder.build();
        this.clientId = clientId;
        this.clientSecret = clientSecret;
    }

    /** 운영에서 쓰는 RestClient. 테스트는 MockRestServiceServer를 묶은 빌더를 넘긴다 */
    static RestClient.Builder timeoutRestClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(CONNECT_TIMEOUT);
        factory.setReadTimeout(READ_TIMEOUT);
        return RestClient.builder().requestFactory(factory);
    }

    @Override
    public final SocialUserInfo fetchUserInfo(String authorizationCode, String redirectUri) {
        if (clientId.isBlank() || clientSecret.isBlank()) {
            throw failure(ErrorCode.SOCIAL_NOT_CONFIGURED);
        }
        try {
            return requestUserInfo(authorizationCode, redirectUri);
        } catch (RestClientException e) {
            // 제공자 5xx, 연결 실패, 시간 초과. 제공자가 거절한 4xx는 onStatus에서 SOCIAL_AUTH_FAILED가 된다
            throw failure(ErrorCode.SOCIAL_UNAVAILABLE);
        }
    }

    /** 키가 있을 때만 부른다. 통신 실패는 RestClientException으로 던지면 된다 */
    protected abstract SocialUserInfo requestUserInfo(String authorizationCode, String redirectUri);

    /** 토큰 엔드포인트에 폼을 보내 제공자의 액세스 토큰을 받는다 */
    protected String requestAccessToken(String tokenUrl, MultiValueMap<String, String> form) {
        TokenBody token = restClient.post().uri(tokenUrl)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .accept(MediaType.APPLICATION_JSON)
                .body(form)
                .retrieve()
                .onStatus(HttpStatusCode::is4xxClientError, (request, response) -> {
                    throw failure(ErrorCode.SOCIAL_AUTH_FAILED);
                })
                .body(TokenBody.class);
        // GitHub은 잘못된 코드에도 200과 {"error": ...}로 답한다
        if (token == null || token.accessToken() == null || token.accessToken().isBlank()) {
            throw failure(ErrorCode.SOCIAL_AUTH_FAILED);
        }
        return token.accessToken();
    }

    /** 제공자의 액세스 토큰으로 회원 정보 API를 부를 요청. 4xx는 인증 실패로 본다 */
    protected RestClient.ResponseSpec getWithAccessToken(String url, String accessToken) {
        return restClient.get().uri(url)
                .header("Authorization", "Bearer " + accessToken)
                .retrieve()
                .onStatus(HttpStatusCode::is4xxClientError, (request, response) -> {
                    throw failure(ErrorCode.SOCIAL_AUTH_FAILED);
                });
    }

    /** ErrorCode의 문장을 제공자 이름이 들어간 문장으로 바꾼다 */
    protected CustomException failure(ErrorCode errorCode) {
        String name = provider().getDisplayName();
        String detail = switch (errorCode) {
            case SOCIAL_AUTH_FAILED -> name + " 인증에 실패했어요. 다시 시도해 주세요.";
            case SOCIAL_UNAVAILABLE -> name + " 서버와 연결하지 못했어요. 잠시 뒤 다시 시도해 주세요.";
            case SOCIAL_NOT_CONFIGURED -> name + " 로그인이 아직 설정되지 않았어요.";
            default -> errorCode.getMessage();
        };
        return new CustomException(errorCode, detail);
    }

    record TokenBody(@JsonProperty("access_token") String accessToken) {
    }
}
