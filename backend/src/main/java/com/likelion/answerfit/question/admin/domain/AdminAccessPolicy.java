package com.likelion.answerfit.question.admin.domain;

import java.time.Instant;

/** 검증된 계정 정보에 대한 관리자 접근 규칙. */
public final class AdminAccessPolicy {
    public enum Decision { ALLOW, UNAUTHENTICATED, FORBIDDEN }
    public enum Role { ADMIN, USER }
    public enum Status { ACTIVE, SUSPENDED }
    public record Candidate(Long id, Role role, Status status, Instant deletedAt) {}

    private AdminAccessPolicy() {}

    public static Decision decide(Candidate candidate) {
        if (candidate == null || candidate.id() == null || candidate.id() <= 0
                || candidate.role() == null || candidate.status() == null || candidate.deletedAt() != null) {
            return Decision.UNAUTHENTICATED;
        }
        if (candidate.role() != Role.ADMIN || candidate.status() != Status.ACTIVE) return Decision.FORBIDDEN;
        return Decision.ALLOW;
    }
}
