package com.likelion.answerfit.auth.adapter.in.web;

import java.util.Arrays;
import java.util.Locale;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.likelion.answerfit.auth.application.port.in.LocalLoginUseCase;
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
    private final LocalLoginUseCase localLoginUseCase;

    /** 이메일로 가입한 회원의 로그인. 소셜 로그인과 같은 토큰을 준다 */
    @PostMapping("/login")
    public ApiResponse<TokenResponse> login(@Valid @RequestBody LocalLoginRequest request) {
        return ApiResponse.ok(new TokenResponse(localLoginUseCase.login(request.email(), request.password())));
    }

    /** provider: kakao, google, github */
    @PostMapping("/social/{provider}")
    public ApiResponse<TokenResponse> loginWithSocial(
            @PathVariable String provider, @Valid @RequestBody SocialLoginRequest request) {
        String accessToken = socialLoginUseCase.loginOrSignUp(
                new SocialLoginCommand(providerOf(provider), request.code(), request.redirectUri()));
        return ApiResponse.ok(new TokenResponse(accessToken));
    }

    /** 경로의 제공자 이름(`kakao`, `google`, `github`)을 바꾼다. 모르는 이름은 없는 API로 본다 */
    private static SocialProvider providerOf(String path) {
        return Arrays.stream(SocialProvider.values())
                .filter(provider -> provider.name().toLowerCase(Locale.ROOT).equals(path))
                .findFirst()
                .orElseThrow(() -> new CustomException(ErrorCode.API_NOT_FOUND));
    }
}
