package com.likelion.answerfit.interview.application.port.in;

import java.time.Instant;
import java.util.List;

import com.likelion.answerfit.interview.entity.PtPhase;

/** PT 회차의 기사 고르기·메모·발표 시작. 회차 만들기는 InterviewProgressUseCase.create다. */
public interface PtUseCase {

    /** 진행 중인 본인 PT 회차가 아니면 null */
    PtView get(long memberId, long sessionId);

    void select(long memberId, long sessionId, long articleId);

    void writeMemo(long memberId, long sessionId, String memo);

    PtView startPresentation(long memberId, long sessionId);

    record PtView(PtPhase phase, List<Article> articles, Long selectedArticleId, String memo, Instant prepEndsAt,
                  Instant presentationEndsAt, Instant serverTime) {}

    record Article(long id, String title, String summary, String press, String url, Instant publishedAt) {}
}
