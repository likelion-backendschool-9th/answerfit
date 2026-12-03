package com.likelion.answerfit.errorlog.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.likelion.answerfit.errorlog.application.port.in.ErrorLogUseCase.Page;
import com.likelion.answerfit.errorlog.application.port.in.ErrorLogUseCase.Query;

public interface ErrorLogStore {

    /** source는 BACKEND·AI, level은 WARN·ERROR다. aiBootId·aiSeq는 AI 서버 로그를 어디까지 읽었는지 기억한다 */
    record Entry(Instant at, String source, String level, String logger, String message, String exception,
            String aiBootId, Long aiSeq) {
    }

    record AiCursor(String bootId, long seq) {
    }

    void saveAll(List<Entry> entries);

    Page search(Query query);

    /** 마지막으로 저장한 AI 서버 로그의 위치 */
    Optional<AiCursor> lastAiCursor();

    int deleteBefore(Instant cutoff);
}
