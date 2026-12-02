package com.likelion.answerfit.interview.adapter.out.persistence;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Locale;
import java.time.ZoneId;
import java.util.stream.Collectors;
import java.util.LinkedHashMap;
import com.likelion.answerfit.interview.application.port.out.InterviewResultPort;
import com.likelion.answerfit.interview.domain.model.InterviewResultView;
import com.likelion.answerfit.interview.domain.model.InterviewResultView.*;
import com.likelion.answerfit.interview.entity.*;
import com.likelion.answerfit.evaluation.entity.AnswerEvaluation;
import com.likelion.answerfit.evaluation.entity.EvaluationStatus;
import com.likelion.answerfit.document.entity.DocumentGroup;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
@Repository
@RequiredArgsConstructor
public class InterviewResultPersistenceAdapter implements InterviewResultPort {
    private final EntityManager em;
    private Optional<InterviewSession> owned(long memberId, long id, boolean lock) {
        var query = em.createQuery("""
            select s from InterviewSession s where s.id = :id and exists
            (select i.id from Interview i where i.session = s and i.usersId = :member)
            """, InterviewSession.class).setParameter("id", id).setParameter("member", memberId);
        if (lock) query.setLockMode(LockModeType.PESSIMISTIC_WRITE);
        return query.getResultStream().findFirst();
    }
    public Optional<InterviewResultView> get(long memberId, long id) {
        var owned = owned(memberId, id, false);
        if (owned.isEmpty()) return Optional.empty();
        var session = owned.get();
        if (session.getStatus() == SessionStatus.CANCELLED) return Optional.empty();
        if (session.getStatus() == SessionStatus.IN_PROGRESS) return Optional.of(new InterviewResultView("inProgress", null));
        if (session.getStatus() == SessionStatus.ANALYZING) return Optional.of(new InterviewResultView("analyzing", null));
        if (session.getStatus() == SessionStatus.ANALYSIS_FAILED) return Optional.of(new InterviewResultView("failed", null));
        var questions = em.createQuery("select q from InterviewQuestion q left join fetch q.mainQuestion where q.session.id = :id order by q.seq", InterviewQuestion.class)
            .setParameter("id", id).getResultList();
        var evaluations = em.createQuery("select e from AnswerEvaluation e join fetch e.question q where q.session.id = :id", AnswerEvaluation.class)
            .setParameter("id", id).getResultList().stream().filter(e -> e.getStatus() == EvaluationStatus.DONE)
            .collect(Collectors.toMap(AnswerEvaluation::getQuestionId, e -> e));
        if (questions.isEmpty() || questions.stream().anyMatch(q -> !evaluations.containsKey(q.getId())))
            return Optional.of(new InterviewResultView("analyzing", null));
        var parts = em.createQuery("select i from Interview i where i.session.id = :id and i.usersId = :member order by i.sectionOrder", Interview.class)
            .setParameter("id", id).setParameter("member", memberId).getResultList();
        var first = parts.getFirst();
        DocumentGroup group = first.getDocumentGroupId() == null ? null : em.createQuery(
            "select g from DocumentGroup g where g.id = :id and g.userId = :member", DocumentGroup.class)
            .setParameter("id", first.getDocumentGroupId()).setParameter("member", memberId).getResultStream().findFirst().orElse(null);
        Map<Long, String> labels = new LinkedHashMap<>();
        int main = 0;
        for (var q : questions) if (q.isMain()) labels.put(q.getId(), "Q" + (++main));
        Map<Long, Integer> followups = new java.util.HashMap<>();
        var items = questions.stream().map(q -> {
            var e = evaluations.get(q.getId());
            Long parent = q.isMain() ? null : q.getMainQuestion().getId();
            String label = parent == null ? labels.get(q.getId()) : labels.get(parent) + "-" + followups.merge(parent, 1, Integer::sum);
            var checks = new LinkedHashMap<String, Boolean>();
            e.getMatchedKeywords().forEach(keyword -> checks.put(keyword, true));
            e.getMissingKeywords().forEach(keyword -> checks.putIfAbsent(keyword, false));
            return new Item(q.getId().toString(), label, parent == null ? null : parent.toString(),
                switch (q.getInterviewType()) { case CS -> "CS 면접"; case EXPERIENCE -> "경험 면접"; case PERSONALITY -> "인성 면접"; case PT -> "PT 면접"; },
                q.getQuestionText(), q.getQuestionText(), score(e.getTotalScore()), score(e.getAccuracyScore()), text(e.getOverallComment()),
                q.getGazeScore() == null ? null : q.getGazeScore().intValue(), text(e.getNonverbalComment()),
                q.getAnswerSeconds() == null ? null : q.getAnswerSeconds().intValue(), text(e.getOverallComment()),
                checks.entrySet().stream().map(k -> new KeywordCheck(k.getKey(), k.getValue())).toList(), e.getStudyKeywords(),
                text(e.getInterviewerTip()), text(q.getAnswerText()), q.getVideoKey() != null && session.getVideosDeletedAt() == null
                    && (session.getVideoExpiresAt() == null || session.getVideoExpiresAt().isAfter(java.time.Instant.now())));
        }).toList();
        return Optional.of(new InterviewResultView("done", new Result(session.getId().toString(), session.getTitle(), lower(session.getCompanyType()),
            lower(session.getRunMode()), lower(first.getInterviewType()), group == null ? null : group.getId().toString(),
            group == null ? null : group.getName(), session.getStartedAt(), session.getVideoExpiresAt() == null ? null
                : session.getVideoExpiresAt().atZone(ZoneId.of("Asia/Seoul")).toLocalDate().toString(), items)));
    }
    public Optional<Progress> progress(long memberId, long id) {
        var session = owned(memberId, id, false);
        if (session.isEmpty() || session.get().getStatus() == SessionStatus.CANCELLED) return Optional.empty();
        long total = em.createQuery("select count(q) from InterviewQuestion q where q.session.id = :id", Long.class)
            .setParameter("id", id).getSingleResult();
        long done = em.createQuery("select count(e) from AnswerEvaluation e where e.question.session.id = :id and e.status = :status", Long.class)
            .setParameter("id", id).setParameter("status", EvaluationStatus.DONE).getSingleResult();
        int percent = total == 0 ? 0 : (int) (done * 100 / total);
        if (session.get().getStatus() != SessionStatus.COMPLETED) percent = Math.min(percent, 99);
        return Optional.of(new Progress(percent, Math.toIntExact(total), session.get().getStatus() == SessionStatus.ANALYSIS_FAILED));
    }
    public boolean rename(long memberId, long id, String title) {
        var session = owned(memberId, id, true);
        if (session.isEmpty()) return false;
        session.get().changeTitle(title); return true;
    }
    /** 평가할 수 없었던 답변은 점수가 없다. 0점으로 바꾸지 않는다. */
    private static Integer score(Short value) { return value == null ? null : value.intValue(); }
    private static String text(String value) { return value == null ? "" : value; }
    private static String lower(Object value) { return value.toString().toLowerCase(Locale.ROOT); }
}
