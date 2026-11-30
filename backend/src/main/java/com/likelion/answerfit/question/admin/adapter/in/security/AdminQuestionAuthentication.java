package com.likelion.answerfit.question.admin.adapter.in.security;

import java.security.Principal;

import org.jspecify.annotations.Nullable;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionActor;
import com.likelion.answerfit.question.admin.domain.AdminAccessPolicy;
import com.likelion.answerfit.question.auth.QuestionPrincipal;

public final class AdminQuestionAuthentication {

    private AdminQuestionAuthentication() {
    }

    /** 공통 JWT 검증기가 현재 DB에서 읽어 전달한 principal만 소비한다. */
    public static AdminQuestionActor requireAdmin(Principal principal) {
        ErrorCode failure = failure(principal);
        if (failure != null) {
            throw new CustomException(failure);
        }
        return new AdminQuestionActor(((QuestionPrincipal) principal).userId());
    }

    /** HTTP 인가와 모듈 진입점에서 동일한 관리자 판정 규칙을 사용한다. */
    public static boolean canAccess(Principal principal) {
        return failure(principal) == null;
    }

    private static @Nullable ErrorCode failure(Principal principal) {
        if (!(principal instanceof QuestionPrincipal member)) return ErrorCode.UNAUTHORIZED;
        var role = member.role() == null ? null : switch (member.role()) {
            case ADMIN -> AdminAccessPolicy.Role.ADMIN;
            case USER -> AdminAccessPolicy.Role.USER;
        };
        var status = member.status() == null ? null : switch (member.status()) {
            case ACTIVE -> AdminAccessPolicy.Status.ACTIVE;
            case SUSPENDED -> AdminAccessPolicy.Status.SUSPENDED;
        };
        var decision = AdminAccessPolicy.decide(new AdminAccessPolicy.Candidate(member.userId(), role, status, member.deletedAt()));
        return switch (decision) {
            case ALLOW -> null;
            case UNAUTHENTICATED -> ErrorCode.UNAUTHORIZED;
            case FORBIDDEN -> ErrorCode.FORBIDDEN;
        };
    }
}
