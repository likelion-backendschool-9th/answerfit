package com.likelion.answerfit.auth.adapter.in.web;

import com.likelion.answerfit.auth.application.port.in.LinkSocialLoginUseCase;
import com.likelion.answerfit.auth.application.port.in.SocialLoginCommand;
import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.SocialLinkUseCase;
import com.likelion.answerfit.user.domain.model.SocialProvider;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.Locale;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/members/me/links/{provider}")
public class SocialLinkController {
    private final LinkSocialLoginUseCase login;
    private final SocialLinkUseCase links;

    private SocialProvider provider(String value) {
        return Arrays.stream(SocialProvider.values())
                .filter(p -> p.name().toLowerCase(Locale.ROOT).equals(value))
                .findFirst()
                .orElseThrow(
                        () -> new CustomException(ErrorCode.INVALID_INPUT, "지원하지 않는 로그인 방식이에요."));
    }

    @PutMapping
    public ApiResponse<Void> link(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String provider,
            @Valid @RequestBody SocialLoginRequest body) {
        login.link(
                Long.parseLong(jwt.getSubject()),
                new SocialLoginCommand(provider(provider), body.code(), body.redirectUri()));
        return ApiResponse.ok();
    }

    @DeleteMapping
    public ApiResponse<Void> unlink(
            @AuthenticationPrincipal Jwt jwt, @PathVariable String provider) {
        links.unlink(Long.parseLong(jwt.getSubject()), provider(provider));
        return ApiResponse.ok();
    }
}
