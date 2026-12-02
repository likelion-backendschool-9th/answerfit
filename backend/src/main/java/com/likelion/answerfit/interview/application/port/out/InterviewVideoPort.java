package com.likelion.answerfit.interview.application.port.out;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
public interface InterviewVideoPort {
    record Session(Instant expiresAt, boolean deleted, boolean cancelled, List<String> keys) {}
    Optional<Session> lockOwned(long memberId, long sessionId);
    Optional<String> questionKey(long sessionId, long questionId);
    /** 아직 답하지 않은 질문의 답변 음성 키(#137) */
    Optional<String> audioKey(long sessionId, long questionId);
    boolean unanswered(long sessionId, long questionId);
    void attachAudio(long sessionId, long questionId, String key);
    boolean hasQuestion(long sessionId, long questionId);
    Optional<Session> owned(long memberId, long sessionId);
    void attach(long sessionId, long questionId, String key, Instant fallbackExpiry);
    void clear(long sessionId, boolean cancel);
    List<Long> expired(Instant now);
    Optional<Session> lockExpired(long sessionId, Instant now);
}
