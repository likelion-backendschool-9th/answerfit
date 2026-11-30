package com.likelion.answerfit.auth.adapter.in.web;

import jakarta.validation.constraints.NotBlank;

/** code는 제공자가 Redirect URI로 돌려준 인가 코드다 */
public record SocialLoginRequest(
        @NotBlank(message = "인가 코드가 없어요.") String code,
        @NotBlank(message = "Redirect URI가 없어요.") String redirectUri) {
}
