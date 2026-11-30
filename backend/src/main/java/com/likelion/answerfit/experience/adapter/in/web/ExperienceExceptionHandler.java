package com.likelion.answerfit.experience.adapter.in.web;

import com.likelion.answerfit.experience.domain.exception.InvalidExperienceException;
import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.global.exception.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 도메인 규칙 위반을 400 INVALID_INPUT으로 바꾼다. 도메인은 스프링 예외를 모르므로 웹 어댑터가 옮긴다.
 * GlobalExceptionHandler의 Exception 처리(500)보다 먼저 잡도록 순서를 앞에 둔다.
 */
@RestControllerAdvice(assignableTypes = ExperienceController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ExperienceExceptionHandler {

    @ExceptionHandler(InvalidExperienceException.class)
    public ResponseEntity<ApiResponse<Void>> handleInvalidExperience(InvalidExperienceException exception, HttpServletRequest request) {
        ErrorResponse error = new ErrorResponse(request.getRequestURI(), ErrorCode.INVALID_INPUT, exception.getMessage(), null);
        return ResponseEntity.status(ErrorCode.INVALID_INPUT.getHttpStatus()).body(ApiResponse.fail(error));
    }
}
