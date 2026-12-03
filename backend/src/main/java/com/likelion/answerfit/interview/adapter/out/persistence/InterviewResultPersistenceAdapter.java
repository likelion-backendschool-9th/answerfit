package com.likelion.answerfit.interview.adapter.out.persistence;

import com.likelion.answerfit.document.entity.DocumentGroup;
import com.likelion.answerfit.evaluation.entity.AnswerEvaluation;
import com.likelion.answerfit.evaluation.entity.AnswerExperienceFit;
import com.likelion.answerfit.evaluation.entity.EvaluationStatus;
import com.likelion.answerfit.interview.application.port.out.InterviewResultPort;
import com.likelion.answerfit.interview.domain.model.InterviewResultView;
import com.likelion.answerfit.interview.domain.model.InterviewResultView.ExperienceFit;
import com.likelion.answerfit.interview.domain.model.InterviewResultView.Item;
import com.likelion.answerfit.interview.domain.model.InterviewResultView.KeywordCheck;
import com.likelion.answerfit.interview.domain.model.InterviewResultView.Progress;
import com.likelion.answerfit.interview.domain.model.InterviewResultView.Result;
import com.likelion.answerfit.interview.domain.model.InterviewResultView.Section;
import com.likelion.answerfit.interview.entity.InterviewType;
import com.likelion.answerfit.interview.entity.Interview;
import com.likelion.answerfit.interview.entity.InterviewQuestion;
import com.likelion.answerfit.interview.entity.InterviewSession;
import com.likelion.answerfit.interview.entity.SessionStatus;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Repository;

import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class InterviewResultPersistenceAdapter implements InterviewResultPort {
    private final EntityManager em;

    private Optional<InterviewSession> owned(long memberId, long id, boolean lock) {
        var query =
                em.createQuery(
                                """
select s from InterviewSession s where s.id = :id and exists
(select i.id from Interview i where i.session = s and i.usersId = :member)
""",
                                InterviewSession.class)
                        .setParameter("id", id)
                        .setParameter("member", memberId);
        if (lock) query.setLockMode(LockModeType.PESSIMISTIC_WRITE);
        return query.getResultStream().findFirst();
    }

    /** 메인 질문 ID별 경험 적합도. 경험 제목은 지금 남아 있는 회원의 경험에서 가져온다. */
    private Map<Long, ExperienceFit> experienceFits(long sessionId, long memberId) {
        var rows =
                em.createQuery(
                                "select f from AnswerExperienceFit f where f.question.session.id = :id",
                                AnswerExperienceFit.class)
                        .setParameter("id", sessionId)
                        .getResultList();
        if (rows.isEmpty()) return Map.of();
        var ids =
                rows.stream()
                        .flatMap(
                                f ->
                                        java.util.stream.Stream.of(
                                                f.getUsedExperienceId(),
                                                f.getRecommendedExperienceId()))
                        .filter(java.util.Objects::nonNull)
                        .distinct()
                        .toList();
        Map<Long, String> titles = new java.util.HashMap<>();
        if (!ids.isEmpty()) {
            List<?> found =
                    em.createNativeQuery(
                                    "select id, title from experiences where users_id = :member and id in"
                                            + " (:ids)")
                            .setParameter("member", memberId)
                            .setParameter("ids", ids)
                            .getResultList();
            for (Object row : found) {
                var columns = (Object[]) row;
                titles.put(((Number) columns[0]).longValue(), (String) columns[1]);
            }
        }
        Map<Long, ExperienceFit> fits = new java.util.HashMap<>();
        for (var f : rows) {
            String used = f.getUsedExperienceId() == null ? null : titles.get(f.getUsedExperienceId());
            fits.put(
                    f.getQuestionId(),
                    new ExperienceFit(
                            used == null ? null : f.getFitLevel(),
                            used,
                            f.getRecommendedExperienceId() == null
                                    ? null
                                    : titles.get(f.getRecommendedExperienceId()),
                            f.getFitComment() == null ? "" : f.getFitComment(),
                            used == null || f.getMismatchComment() == null ? "" : f.getMismatchComment()));
        }
        return fits;
    }

    public Optional<InterviewResultView> get(long memberId, long id) {
        var owned = owned(memberId, id, false);
        if (owned.isEmpty()) return Optional.empty();
        var session = owned.get();
        if (session.getStatus() == SessionStatus.CANCELLED) return Optional.empty();
        if (session.getStatus() == SessionStatus.IN_PROGRESS)
            return Optional.of(new InterviewResultView("inProgress", null));
        if (session.getStatus() == SessionStatus.ANALYZING)
            return Optional.of(new InterviewResultView("analyzing", null));
        // 자동 재시도 뒤에도 분석에 실패했다. 화면이 다시 분석을 요청하게 한다(#118).
        if (session.getStatus() == SessionStatus.ANALYSIS_FAILED)
            return Optional.of(new InterviewResultView("failed", null));
        var questions =
                em.createQuery(
                                "select q from InterviewQuestion q left join fetch q.mainQuestion"
                                        + " where q.session.id = :id order by q.seq",
                                InterviewQuestion.class)
                        .setParameter("id", id)
                        .getResultList();
        if (questions.isEmpty()) {
            return Optional.empty();
        }
        // 완료 회차는 실패·누락 평가가 있어도 저장된 답변을 보여 준다.
        var evaluations =
                em
                        .createQuery(
                                "select e from AnswerEvaluation e join fetch e.question q where"
                                        + " q.session.id = :id",
                                AnswerEvaluation.class)
                        .setParameter("id", id)
                        .getResultList()
                        .stream()
                        .filter(e -> e.getStatus() == EvaluationStatus.DONE)
                        .collect(Collectors.toMap(AnswerEvaluation::getQuestionId, e -> e));
        var parts =
                em.createQuery(
                                "select i from Interview i where i.session.id = :id and i.usersId ="
                                        + " :member order by i.sectionOrder",
                                Interview.class)
                        .setParameter("id", id)
                        .setParameter("member", memberId)
                        .getResultList();
        var first = parts.getFirst();
        DocumentGroup group =
                first.getDocumentGroupId() == null
                        ? null
                        : em.createQuery(
                                        "select g from DocumentGroup g where g.id = :id and"
                                                + " g.userId = :member",
                                        DocumentGroup.class)
                                .setParameter("id", first.getDocumentGroupId())
                                .setParameter("member", memberId)
                                .getResultStream()
                                .findFirst()
                                .orElse(null);
        var fits = experienceFits(id, memberId);
        // 묶은 면접은 섹션마다 Q1부터 센다.
        Map<Long, String> labels = new LinkedHashMap<>();
        Map<InterviewType, Integer> mains = new java.util.EnumMap<>(InterviewType.class);
        for (var q : questions)
            if (q.isMain())
                labels.put(q.getId(), "Q" + mains.merge(q.getInterviewType(), 1, Integer::sum));
        Map<Long, Integer> followups = new java.util.HashMap<>();
        var items =
                questions.stream()
                        .map(
                                q -> {
                                    var e = evaluations.get(q.getId());
                                    Long parent = q.isMain() ? null : q.getMainQuestion().getId();
                                    String label =
                                            parent == null
                                                    ? labels.get(q.getId())
                                                    : labels.get(parent)
                                                            + "-"
                                                            + followups.merge(
                                                                    parent, 1, Integer::sum);
                                    var checks = new LinkedHashMap<String, Boolean>();
                                    if (e != null) {
                                        e.getMatchedKeywords()
                                                .forEach(keyword -> checks.put(keyword, true));
                                        e.getMissingKeywords()
                                                .forEach(
                                                        keyword ->
                                                                checks.putIfAbsent(keyword, false));
                                    }
                                    String comment =
                                            e == null ? "평가하지 못했어요." : text(e.getOverallComment());
                                    return new Item(
                                            q.getId().toString(),
                                            label,
                                            parent == null ? null : parent.toString(),
                                            switch (q.getInterviewType()) {
                                                case CS -> "CS 면접";
                                                case EXPERIENCE -> "경험 면접";
                                                case PERSONALITY -> "인성 면접";
                                                case PT -> "PT 면접";
                                            },
                                            q.getQuestionText(),
                                            q.getQuestionText(),
                                            e == null || e.getTotalScore() == null
                                                    ? null
                                                    : e.getTotalScore().intValue(),
                                            e == null || e.getAccuracyScore() == null
                                                    ? null
                                                    : e.getAccuracyScore().intValue(),
                                            comment,
                                            q.getGazeScore() == null
                                                    ? null
                                                    : q.getGazeScore().intValue(),
                                            e == null
                                                    ? "평가하지 못했어요."
                                                    : text(e.getNonverbalComment()),
                                            q.getAnswerSeconds() == null
                                                    ? null
                                                    : q.getAnswerSeconds().intValue(),
                                            comment,
                                            checks.entrySet().stream()
                                                    .map(
                                                            k ->
                                                                    new KeywordCheck(
                                                                            k.getKey(),
                                                                            k.getValue()))
                                                    .toList(),
                                            e == null ? List.of() : e.getStudyKeywords(),
                                            e == null ? "" : text(e.getInterviewerTip()),
                                            text(q.getAnswerText()),
                                            q.getVideoKey() != null
                                                    && session.getVideosDeletedAt() == null
                                                    && (session.getVideoExpiresAt() == null
                                                            || session.getVideoExpiresAt()
                                                                    .isAfter(
                                                                            java.time.Instant
                                                                                    .now())),
                                            lower(q.getInterviewType()), fits.get(q.getId()));
                                })
                        .toList();
        return Optional.of(
                new InterviewResultView(
                        "done",
                        new Result(
                                session.getId().toString(),
                                session.getTitle(),
                                lower(session.getCompanyType()),
                                lower(session.getRunMode()),
                                lower(first.getInterviewType()),
                                group == null ? null : group.getId().toString(),
                                group == null ? null : group.getName(),
                                session.getStartedAt(),
                                session.getVideoExpiresAt() == null
                                        ? null
                                        : session.getVideoExpiresAt()
                                                .atZone(ZoneId.of("Asia/Seoul"))
                                                .toLocalDate()
                                                .toString(),
                                session.getTotalScore() == null ? null : (int) Math.round(session.getTotalScore().doubleValue()),
                                parts.stream()
                                        .map(
                                                part ->
                                                        new Section(
                                                                lower(part.getInterviewType()),
                                                                part.getQuestionCount(),
                                                                part.getTotalScore() == null
                                                                        ? null
                                                                        : part.getTotalScore()
                                                                                .setScale(
                                                                                        0,
                                                                                        java.math
                                                                                                .RoundingMode
                                                                                                .HALF_UP)
                                                                                .intValue()))
                                        .toList(),
                                items)));
    }

    public Optional<Progress> progress(long memberId, long id) {
        var session = owned(memberId, id, false);
        if (session.isEmpty() || session.get().getStatus() == SessionStatus.CANCELLED)
            return Optional.empty();
        long total =
                em.createQuery(
                                "select count(q) from InterviewQuestion q where q.session.id = :id",
                                Long.class)
                        .setParameter("id", id)
                        .getSingleResult();
        long done =
                em.createQuery(
                                "select count(e) from AnswerEvaluation e where"
                                        + " e.question.session.id = :id and e.status = :status",
                                Long.class)
                        .setParameter("id", id)
                        .setParameter("status", EvaluationStatus.DONE)
                        .getSingleResult();
        int percent =
                session.get().getStatus() == SessionStatus.COMPLETED
                        ? 100
                        : total == 0 ? 0 : (int) (done * 100 / total);
        if (session.get().getStatus() != SessionStatus.COMPLETED) percent = Math.min(percent, 99);
        return Optional.of(
                new Progress(percent, Math.toIntExact(total),
                        session.get().getStatus() == SessionStatus.ANALYSIS_FAILED));
    }

    public boolean rename(long memberId, long id, String title) {
        var session = owned(memberId, id, true);
        if (session.isEmpty()) return false;
        session.get().changeTitle(title);
        return true;
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    private static String lower(Object value) {
        return value.toString().toLowerCase(Locale.ROOT);
    }
}
