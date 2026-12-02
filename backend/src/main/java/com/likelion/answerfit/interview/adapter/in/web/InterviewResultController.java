package com.likelion.answerfit.interview.adapter.in.web;

import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.interview.application.port.in.InterviewResultUseCase;
import com.likelion.answerfit.interview.domain.model.InterviewResultView;

import lombok.RequiredArgsConstructor;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/interviews/{id}")
public class InterviewResultController {
    private final InterviewResultUseCase results;

    public record Rename(String title) {}

    @GetMapping("/result")
    public ApiResponse<InterviewResultView> get(
            @AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return ApiResponse.ok(results.get(Long.parseLong(jwt.getSubject()), id));
    }

    @GetMapping("/analysis")
    public ApiResponse<InterviewResultView.Progress> progress(
            @AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return ApiResponse.ok(results.progress(Long.parseLong(jwt.getSubject()), id));
    }

    @PostMapping("/title")
    public ApiResponse<Void> rename(
            @AuthenticationPrincipal Jwt jwt, @PathVariable long id, @RequestBody Rename body) {
        results.rename(Long.parseLong(jwt.getSubject()), id, body.title());
        return ApiResponse.ok();
    }
}
