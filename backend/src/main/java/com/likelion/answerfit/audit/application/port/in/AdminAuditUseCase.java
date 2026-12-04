package com.likelion.answerfit.audit.application.port.in;

import java.time.Instant;
import java.util.List;

/** 관리자 이력 조회. docs/backend/audit/README.md */
public interface AdminAuditUseCase {

    Page search(Query query);

    /** 보관 기간(1년)이 지난 이력을 지우고 지운 수를 준다 */
    int purgeExpired();

    /** actorId·action이 null이면 모두 본다. from은 포함, to는 포함하지 않는 시각이다 */
    record Query(Long actorId, AdminAction action, Instant from, Instant to, int page, int pageSize) {
    }

    /** actor는 조치한 관리자의 지금 닉네임이다. 탈퇴했으면 "탈퇴회원"이다 */
    record Item(long id, Instant at, long actorId, String actor, AdminAction action, String targetId, String target,
            String reason, String detail) {
    }

    record Page(List<Item> items, int page, int pageSize, long totalCount) {

        public int totalPages() {
            return (int) Math.max(1, (totalCount + pageSize - 1) / pageSize);
        }
    }
}
