package com.likelion.answerfit.user.adapter.in.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.user.application.port.in.SignupUseCase;

import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class NicknameAvailabilityController {

    private final SignupUseCase signupUseCase;

    @GetMapping("/nickname-available")
    public ApiResponse<AvailabilityResponse> check(
            @RequestParam
            @Pattern(regexp = "[가-힣A-Za-z0-9]{2,12}", message = "닉네임은 2~12자의 한글, 영문, 숫자만 사용할 수 있습니다.")
            String nickname) {
        return ApiResponse.ok(new AvailabilityResponse(signupUseCase.isNicknameAvailable(nickname)));
    }

    public record AvailabilityResponse(boolean available) {}
}
