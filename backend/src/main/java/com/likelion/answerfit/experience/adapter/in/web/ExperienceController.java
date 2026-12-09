package com.likelion.answerfit.experience.adapter.in.web;

import com.likelion.answerfit.experience.application.port.in.ExperienceUseCase;
import com.likelion.answerfit.global.common.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 로그인한 회원의 경험. 회원 ID는 토큰의 subject다 */
@RestController
@RequestMapping("/api/v1/experiences")
@RequiredArgsConstructor
public class ExperienceController {

    private final ExperienceUseCase experienceUseCase;

    @GetMapping
    public ApiResponse<List<ExperienceResponse>> list(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.ok(experienceUseCase.list(userId(jwt)).stream().map(ExperienceResponse::from).toList());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ExperienceResponse> create(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody ExperienceRequest request
    ) {
        return ApiResponse.ok(ExperienceResponse.from(experienceUseCase.create(userId(jwt), request.toCommand(), idempotencyKey)));
    }

    @PutMapping("/{id}")
    public ApiResponse<ExperienceResponse> update(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id, @Valid @RequestBody ExperienceRequest request) {
        return ApiResponse.ok(ExperienceResponse.from(experienceUseCase.update(userId(jwt), id, request.toCommand())));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        experienceUseCase.delete(userId(jwt), id);
        return ApiResponse.ok();
    }

    private static Long userId(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
