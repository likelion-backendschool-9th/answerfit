package com.likelion.answerfit.auth.application.port.in;

import com.likelion.answerfit.user.domain.model.SocialProvider;

/** authorizationCode는 제공자가 Redirect URI로 돌려준 인가 코드다 */
public record SocialLoginCommand(SocialProvider provider, String authorizationCode, String redirectUri) {
}
