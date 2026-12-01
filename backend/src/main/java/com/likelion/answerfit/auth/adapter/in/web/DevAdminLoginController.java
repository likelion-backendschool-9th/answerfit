package com.likelion.answerfit.auth.adapter.in.web;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.likelion.answerfit.auth.application.port.in.DevAdminLoginUseCase;
import com.likelion.answerfit.global.common.ApiResponse;

import lombok.RequiredArgsConstructor;

/**
 * 운영 배포 전 삭제 (#69). 토큰 없이 누구나 부를 수 있고, 부르면 관리자 토큰을 준다.
 * 지울 때: 이 컨트롤러, DevAdminLoginUseCase·Service, user의 DevAdminUseCase·Service, User.createAdmin, 프론트 DevAdminLogin
 */
@RestController
@RequestMapping("/api/v1/auth/dev")
@RequiredArgsConstructor
public class DevAdminLoginController {

    private final DevAdminLoginUseCase devAdminLoginUseCase;

    @PostMapping("/admin")
    public ApiResponse<TokenResponse> loginAsAdmin() {
        return ApiResponse.ok(new TokenResponse(devAdminLoginUseCase.login()));
    }
}
