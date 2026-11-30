package com.likelion.answerfit.user.application.port.in;

import com.likelion.answerfit.user.domain.model.SocialProvider;

/** 제공자가 준 회원 정보. email과 nickname은 없을 수 있다 */
public record SocialSignupCommand(SocialProvider provider, String providerUserId, String email, boolean emailVerified, String nickname) {
}
