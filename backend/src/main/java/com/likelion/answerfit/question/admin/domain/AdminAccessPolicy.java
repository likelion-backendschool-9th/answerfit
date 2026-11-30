package com.likelion.answerfit.question.admin.domain;

/** 인증 경계가 전달한 현재 계정 상태에 대한 관리자 접근 규칙. */
public final class AdminAccessPolicy {
    public enum Decision { ALLOW, UNAUTHENTICATED, FORBIDDEN }

    private AdminAccessPolicy() {}

    public static Decision decide(Long id, boolean hasRole, boolean hasStatus,
            boolean deleted, boolean admin, boolean active) {
        if (id == null || id <= 0 || !hasRole || !hasStatus || deleted) return Decision.UNAUTHENTICATED;
        if (!admin || !active) return Decision.FORBIDDEN;
        return Decision.ALLOW;
    }
}
