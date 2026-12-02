package com.likelion.answerfit.evaluation.adapter.in.web;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.likelion.answerfit.evaluation.application.port.in.AnswerEvaluationUseCase;
import com.likelion.answerfit.global.common.ApiResponse;

import lombok.RequiredArgsConstructor;

/** 분석에 실패한 회차를 다시 분석한다. 회원 ID는 토큰의 subject다 */
@RestController
@RequiredArgsConstructor
public class AnalysisController {

    private final AnswerEvaluationUseCase evaluations;

    @PostMapping("/api/v1/interviews/{sessionId}/analysis/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<Void> retry(@AuthenticationPrincipal Jwt jwt, @PathVariable long sessionId) {
        evaluations.retry(Long.parseLong(jwt.getSubject()), sessionId);
        return ApiResponse.ok();
    }
}
