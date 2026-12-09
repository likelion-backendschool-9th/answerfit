package com.likelion.answerfit.interview.application.port.out;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
public interface InterviewVideoPort {
    record Session(Instant expiresAt, boolean deleted, boolean cancelled, List<String> keys) {}
    Optional<Session> lockOwned(long memberId, long sessionId);
    Optional<String> questionKey(long sessionId, long questionId);
    boolean hasQuestion(long sessionId, long questionId);
    Optional<Session> owned(long memberId, long sessionId);
    /** audioKey는 없으면 null이다. keys()에는 영상과 음성 키가 모두 들어 있다. */
    void attach(long sessionId, long questionId, String key, String audioKey, Instant fallbackExpiry);
    void clear(long sessionId, boolean cancel);
    List<Long> expired(Instant now);
    Optional<Session> lockExpired(long sessionId, Instant now);
}
