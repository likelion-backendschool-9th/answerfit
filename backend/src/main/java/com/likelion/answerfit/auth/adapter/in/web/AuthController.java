package com.likelion.answerfit.auth.adapter.in.web;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.likelion.answerfit.auth.application.port.in.SocialLoginCommand;
import com.likelion.answerfit.auth.application.port.in.SocialLoginUseCase;
import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.domain.model.SocialProvider;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final SocialLoginUseCase socialLoginUseCase;

    /** provider: kakao, google, github */
    @PostMapping("/social/{provider}")
    public ApiResponse<TokenResponse> loginWithSocial(
            @PathVariable String provider, @Valid @RequestBody SocialLoginRequest request) {
        SocialProvider socialProvider = SocialProvider.fromPath(provider)
                .orElseThrow(() -> new CustomException(ErrorCode.API_NOT_FOUND));
        String accessToken = socialLoginUseCase.loginOrSignUp(
                new SocialLoginCommand(socialProvider, request.code(), request.redirectUri()));
        return ApiResponse.ok(new TokenResponse(accessToken));
    }
}
