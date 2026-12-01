package com.likelion.answerfit.document.adapter.in.web;
import com.likelion.answerfit.document.application.port.in.DocumentAnalysisUseCase;
import com.likelion.answerfit.global.common.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import lombok.RequiredArgsConstructor;
@RestController
@RequiredArgsConstructor
public class DocumentAnalysisController {
    private final DocumentAnalysisUseCase analysis;
    @PostMapping("/api/v1/document-groups/{id}/analysis")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<Void> analyze(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        analysis.analyze(Long.parseLong(jwt.getSubject()), id); return ApiResponse.ok();
    }
}
