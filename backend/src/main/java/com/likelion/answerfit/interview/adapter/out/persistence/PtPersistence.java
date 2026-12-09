package com.likelion.answerfit.interview.adapter.out.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.function.Consumer;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.interview.application.port.in.PtUseCase.Article;
import com.likelion.answerfit.interview.application.port.in.PtUseCase.PtView;
import com.likelion.answerfit.interview.application.port.out.PtStore;
import com.likelion.answerfit.interview.entity.Interview;
import com.likelion.answerfit.interview.entity.InterviewPt;
import com.likelion.answerfit.interview.entity.InterviewPtArticle;
import com.likelion.answerfit.interview.entity.InterviewSession;
import com.likelion.answerfit.interview.entity.SessionStatus;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

@Repository
public class PtPersistence implements PtStore {

    private final EntityManager em;
    private final TransactionTemplate transaction;

    public PtPersistence(EntityManager em, PlatformTransactionManager transactions) {
        this.em = em;
        this.transaction = new TransactionTemplate(transactions);
    }

    @Override
    public Optional<PtView> find(long memberId, long sessionId, Instant now) {
        return transaction.execute(status -> {
            if (!inProgress(memberId, sessionId)) return Optional.<PtView>empty();
            var pt = em.find(InterviewPt.class, sessionId);
            return pt == null ? Optional.<PtView>empty() : Optional.of(view(pt, now));
        });
    }

    @Override
    public void select(long memberId, long sessionId, long articleId, Instant now) {
        change(memberId, sessionId, pt -> {
            var article = em.find(InterviewPtArticle.class, articleId);
            if (article == null || !article.getSessionId().equals(sessionId)) {
                throw new CustomException(ErrorCode.INVALID_INPUT, "이 면접의 기사 후보가 아니에요.");
            }
            pt.select(articleId, now);
        });
    }

    @Override
    public void writeMemo(long memberId, long sessionId, String memo) {
        change(memberId, sessionId, pt -> pt.writeMemo(memo));
    }

    @Override
    public PtView startPresentation(long memberId, long sessionId, Instant now) {
        return transaction.execute(status -> {
            var pt = locked(memberId, sessionId);
            apply(() -> pt.startPresentation(now));
            return view(pt, now);
        });
    }

    private void change(long memberId, long sessionId, Consumer<InterviewPt> action) {
        transaction.executeWithoutResult(status -> {
            var pt = locked(memberId, sessionId);
            apply(() -> action.accept(pt));
        });
    }

    /**
     * 남의 회차는 403, 끝났거나 PT가 아닌 회차는 409다.
     * 면접 종료(finish)와 같은 회차 잠금을 먼저 잡고 상태를 새로 읽는다. 종료가 먼저 끝났으면 바뀐 상태를 보고 거절한다.
     */
    private InterviewPt locked(long memberId, long sessionId) {
        if (!owns(memberId, sessionId)) throw new CustomException(ErrorCode.FORBIDDEN);
        var session = em.find(InterviewSession.class, sessionId, LockModeType.PESSIMISTIC_WRITE);
        var pt = em.find(InterviewPt.class, sessionId, LockModeType.PESSIMISTIC_WRITE);
        if (pt == null || session == null || session.getStatus() != SessionStatus.IN_PROGRESS) {
            throw new CustomException(ErrorCode.INTERVIEW_STATE_CONFLICT, "진행 중인 PT 면접이 아니에요.");
        }
        return pt;
    }

    private static void apply(Runnable action) {
        try {
            action.run();
        } catch (IllegalStateException conflict) {
            throw new CustomException(ErrorCode.INTERVIEW_STATE_CONFLICT, conflict.getMessage());
        }
    }

    private boolean inProgress(long memberId, long sessionId) {
        var section = section(memberId, sessionId);
        return section != null && section.getSession().getStatus() == SessionStatus.IN_PROGRESS;
    }

    // 회차를 영속성 컨텍스트에 올리지 않아야 뒤의 잠금 조회가 최신 상태를 읽는다.
    private boolean owns(long memberId, long sessionId) {
        return em.createQuery("""
                select count(i) from Interview i where i.session.id = :id and i.usersId = :member
                """, Long.class).setParameter("id", sessionId).setParameter("member", memberId).getSingleResult() > 0;
    }

    private Interview section(long memberId, long sessionId) {
        return em.createQuery("""
                select i from Interview i join fetch i.session where i.session.id = :id and i.usersId = :member
                """, Interview.class).setParameter("id", sessionId).setParameter("member", memberId)
                .setMaxResults(1).getResultStream().findFirst().orElse(null);
    }

    private PtView view(InterviewPt pt, Instant now) {
        var articles = em.createQuery("select a from InterviewPtArticle a where a.sessionId = :id order by a.seq",
                InterviewPtArticle.class).setParameter("id", pt.getSessionId()).getResultList().stream()
                .map(a -> new Article(a.getId(), a.getTitle(), a.getSummary(), a.getPress(), a.getUrl(), a.getPublishedAt(),
                        a.getTaskId(), a.getBackground(), a.getArtifact()))
                .toList();
        return new PtView(pt.getPhase(), articles, pt.getSelectedArticleId(), pt.getMemo(), pt.getPrepEndsAt(),
                pt.getPresentationEndsAt(), now);
    }
}
