package com.likelion.answerfit.learning.adapter.in.web;

import com.likelion.answerfit.learning.application.port.in.LearningUseCase;
import com.likelion.answerfit.learning.domain.model.Learning;
import com.likelion.answerfit.global.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class LearningController {
    private final LearningUseCase learning;

    @GetMapping("/api/v1/members/me/learning")
    public ApiResponse<Learning> get(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.ok(learning.get(Long.parseLong(jwt.getSubject())));
    }
}
