package com.likelion.answerfit.learning.adapter.out.persistence;

import java.time.Instant;
import java.util.List;
import com.likelion.answerfit.learning.application.port.out.LearningPort;
import com.likelion.answerfit.learning.domain.model.Learning.Attempt;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class LearningPersistenceAdapter implements LearningPort {
    private final EntityManager entityManager;

    public List<Attempt> attempts(long memberId) {
        return entityManager.createQuery("""
                select c.name, e.totalScore, s.startedAt
                from AnswerEvaluation e join e.question q join q.session s
                join Question bank on bank.id = q.bankQuestionId join bank.category c
                where e.status = com.likelion.answerfit.evaluation.entity.EvaluationStatus.DONE
                  and e.totalScore is not null
                  and q.interviewType = com.likelion.answerfit.interview.entity.InterviewType.CS
                  and s.status = com.likelion.answerfit.interview.entity.SessionStatus.COMPLETED
                  and exists (select i.id from Interview i where i.session = s and i.usersId = :memberId)
                """, Object[].class).setParameter("memberId", memberId).getResultList().stream()
                .map(row -> new Attempt((String) row[0], ((Number) row[1]).intValue(), (Instant) row[2])).toList();
    }

    public List<Instant> completed(long memberId) {
        return entityManager.createQuery("""
                select s.startedAt from InterviewSession s
                where s.status = com.likelion.answerfit.interview.entity.SessionStatus.COMPLETED
                  and exists (select i.id from Interview i where i.session = s and i.usersId = :memberId)
                """, Instant.class).setParameter("memberId", memberId).getResultList();
    }
}
