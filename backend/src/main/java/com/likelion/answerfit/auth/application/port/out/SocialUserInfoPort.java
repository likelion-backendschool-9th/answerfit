package com.likelion.answerfit.auth.application.port.out;

import com.likelion.answerfit.auth.domain.model.SocialUserInfo;
import com.likelion.answerfit.user.domain.model.SocialProvider;

/** 소셜 로그인 제공자 하나와 통신한다. 제공자마다 어댑터가 하나씩 있다(`adapter/out/social`). */
public interface SocialUserInfoPort {

    /** 이 어댑터가 맡은 제공자 */
    SocialProvider provider();

    /**
     * 인가 코드를 제공자의 액세스 토큰으로 바꾸고 회원 정보를 가져온다.
     * 제공자가 거절하면 SOCIAL_AUTH_FAILED, 응답하지 않으면 SOCIAL_UNAVAILABLE, 키가 없으면 SOCIAL_NOT_CONFIGURED
     */
    SocialUserInfo fetchUserInfo(String authorizationCode, String redirectUri);
}
