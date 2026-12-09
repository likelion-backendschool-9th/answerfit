package com.likelion.answerfit.errorlog.application.port.in;

import java.time.Instant;
import java.util.List;

/** 관리자 오류 로그. Spring과 AI 서버의 경고·오류를 14일 동안 보여 준다. docs/backend/errorlog/README.md */
public interface ErrorLogUseCase {

    Page search(Query query);

    /** level이 null이면 경고와 오류를 모두, source가 null이면 두 서버를 모두 본다. from·to는 포함 범위다 */
    record Query(String level, String source, Instant from, Instant to, int page, int pageSize) {
    }

    /** exception은 예외 종류와 호출 위치다. 예외 메시지는 원문이 섞일 수 있어 남기지 않는다 */
    record Item(long id, Instant at, String source, String level, String logger, String message, String exception) {
    }

    record Page(List<Item> items, int page, int pageSize, long totalCount) {

        public int totalPages() {
            return (int) Math.max(1, (totalCount + pageSize - 1) / pageSize);
        }
    }
}
