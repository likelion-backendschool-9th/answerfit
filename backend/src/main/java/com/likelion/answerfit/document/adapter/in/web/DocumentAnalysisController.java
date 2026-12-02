package com.likelion.answerfit.document.adapter.in.web;

import com.likelion.answerfit.document.application.port.in.DocumentAnalysisUseCase;
import com.likelion.answerfit.global.common.ApiResponse;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class DocumentAnalysisController {
    private final DocumentAnalysisUseCase analysis;

    @PostMapping("/api/v1/document-groups/{id}/analysis")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<Void> analyze(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        analysis.analyze(Long.parseLong(jwt.getSubject()), id);
        return ApiResponse.ok();
    }
}
