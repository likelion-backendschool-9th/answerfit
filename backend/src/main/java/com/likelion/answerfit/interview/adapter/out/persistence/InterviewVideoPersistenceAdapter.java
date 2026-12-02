package com.likelion.answerfit.interview.adapter.out.persistence;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import com.likelion.answerfit.interview.application.port.out.InterviewVideoPort;
import com.likelion.answerfit.interview.entity.InterviewSession;
import com.likelion.answerfit.interview.entity.InterviewQuestion;
import com.likelion.answerfit.interview.entity.SessionStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Repository;
import lombok.RequiredArgsConstructor;
@Repository
@RequiredArgsConstructor
public class InterviewVideoPersistenceAdapter implements InterviewVideoPort {
    private final EntityManager em;
    private Optional<InterviewSession> session(long memberId, long sessionId, boolean lock) {
        var query = em.createQuery("""
            select s from InterviewSession s where s.id = :id and exists
            (select i.id from Interview i where i.session = s and i.usersId = :member)
            """, InterviewSession.class).setParameter("id", sessionId).setParameter("member", memberId);
        if (lock) query.setLockMode(LockModeType.PESSIMISTIC_WRITE);
        return query.getResultStream().findFirst();
    }
    private Session view(InterviewSession session) {
        var keys = new java.util.ArrayList<>(em.createQuery("select q.videoKey from InterviewQuestion q where q.session.id = :id and q.videoKey is not null", String.class)
            .setParameter("id", session.getId()).getResultList());
        // 글자로 바꾸기 전에 남은 답변 음성도 영상과 함께 지운다.
        keys.addAll(em.createQuery("select q.audioKey from InterviewQuestion q where q.session.id = :id and q.audioKey is not null", String.class)
            .setParameter("id", session.getId()).getResultList());
        return new Session(session.getVideoExpiresAt(), session.getVideosDeletedAt() != null,
            session.getStatus() == SessionStatus.CANCELLED, keys);
    }
    public Optional<Session> owned(long memberId, long sessionId) { return session(memberId, sessionId, false).map(this::view); }
    public Optional<Session> lockOwned(long memberId, long sessionId) { return session(memberId, sessionId, true).map(this::view); }
    public boolean hasQuestion(long sessionId, long questionId) {
        return em.createQuery("select count(q) from InterviewQuestion q where q.id = :id and q.session.id = :session", Long.class)
            .setParameter("id", questionId).setParameter("session", sessionId).getSingleResult() == 1;
    }
    public Optional<String> questionKey(long sessionId, long questionId) {
        return em.createQuery("select q.videoKey from InterviewQuestion q where q.id = :id and q.session.id = :session and q.videoKey is not null", String.class)
            .setParameter("id", questionId).setParameter("session", sessionId).getResultStream().findFirst();
    }
    public Optional<String> audioKey(long sessionId, long questionId) {
        return em.createQuery("select q.audioKey from InterviewQuestion q where q.id = :id and q.session.id = :session and q.audioKey is not null", String.class)
            .setParameter("id", questionId).setParameter("session", sessionId).getResultStream().findFirst();
    }
    public boolean unanswered(long sessionId, long questionId) {
        return em.createQuery("select count(q) from InterviewQuestion q where q.id = :id and q.session.id = :session and q.answeredAt is null", Long.class)
            .setParameter("id", questionId).setParameter("session", sessionId).getSingleResult() == 1;
    }
    public void attachAudio(long sessionId, long questionId, String key) {
        em.find(InterviewQuestion.class, questionId).storeAudio(key);
    }
    public void attach(long sessionId, long questionId, String key, Instant fallbackExpiry) {
        em.find(InterviewSession.class, sessionId).ensureVideoExpiry(fallbackExpiry);
        em.find(InterviewQuestion.class, questionId).storeVideo(key);
    }
    public void clear(long sessionId, boolean cancel) {
        var session = em.find(InterviewSession.class, sessionId);
        em.createQuery("select q from InterviewQuestion q where q.session.id = :id", InterviewQuestion.class)
            .setParameter("id", sessionId).getResultList().forEach(question -> { question.clearVideo(); question.clearAudio(); });
        if (cancel && session.getStatus() == SessionStatus.IN_PROGRESS) session.cancel();
        if (session.getVideosDeletedAt() == null) session.markVideosDeleted();
    }
    public List<Long> expired(Instant now) {
        return em.createQuery("select s.id from InterviewSession s where s.videoExpiresAt <= :now and s.videosDeletedAt is null order by s.videoExpiresAt, s.id", Long.class)
            .setParameter("now", now).setMaxResults(20).getResultList();
    }
    public Optional<Session> lockExpired(long sessionId, Instant now) {
        return em.createQuery("select s from InterviewSession s where s.id = :id and s.videoExpiresAt <= :now and s.videosDeletedAt is null", InterviewSession.class)
            .setParameter("id", sessionId).setParameter("now", now).setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultStream().findFirst().map(this::view);
    }
}
