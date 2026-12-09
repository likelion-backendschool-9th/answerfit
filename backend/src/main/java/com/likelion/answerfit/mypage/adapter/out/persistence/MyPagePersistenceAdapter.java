package com.likelion.answerfit.mypage.adapter.out.persistence;

import com.likelion.answerfit.document.entity.DocumentGroup;
import com.likelion.answerfit.interview.entity.Interview;
import com.likelion.answerfit.interview.entity.InterviewQuestion;
import com.likelion.answerfit.mypage.adapter.out.persistence.projection.ArchiveQuestionRow;
import com.likelion.answerfit.mypage.application.port.out.MyPagePort;
import com.likelion.answerfit.mypage.domain.model.MyPageData.ArchiveQuestion;
import com.likelion.answerfit.mypage.domain.model.MyPageData.InterviewRecord;
import com.likelion.answerfit.mypage.domain.model.MyPageData.LikedAnswer;
import com.likelion.answerfit.mypage.domain.model.MyPageData.Section;
import com.likelion.answerfit.question.entity.QuestionStatus;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class MyPagePersistenceAdapter implements MyPagePort {
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private final EntityManager em;

    public List<InterviewRecord> records(long memberId) {
        List<Interview> sections =
                em.createQuery(
                                """
select i from Interview i join fetch i.session s
where i.usersId = :member and s.status = com.likelion.answerfit.interview.entity.SessionStatus.COMPLETED
    and s.totalScore is not null
order by s.startedAt desc, s.id desc, i.sectionOrder
""",
                                Interview.class)
                        .setParameter("member", memberId)
                        .getResultList();
        var groupIds =
                sections.stream()
                        .map(Interview::getDocumentGroupId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList();
        Map<Long, String> groups =
                groupIds.isEmpty()
                        ? Map.of()
                        : em
                                .createQuery(
                                        "select g from DocumentGroup g where g.userId = :member and"
                                                + " g.id in :ids",
                                        DocumentGroup.class)
                                .setParameter("member", memberId)
                                .setParameter("ids", groupIds)
                                .getResultList()
                                .stream()
                                .collect(
                                        Collectors.toMap(
                                                DocumentGroup::getId, DocumentGroup::getName));
        Map<Long, List<Interview>> sessions = new LinkedHashMap<>();
        sections.forEach(
                i ->
                        sessions.computeIfAbsent(i.getSession().getId(), key -> new ArrayList<>())
                                .add(i));
        return sessions.values().stream()
                .map(
                        parts -> {
                            var first = parts.getFirst();
                            var session = first.getSession();
                            var scores =
                                    parts.stream()
                                            .map(
                                                    i ->
                                                            new Section(
                                                                    lower(i.getInterviewType()),
                                                                    i.getQuestionCount(),
                                                                    i.getTotalScore() == null
                                                                            ? null
                                                                            : Math.round(
                                                                                    i.getTotalScore()
                                                                                            .doubleValue())))
                                            .toList();
                            Long groupId =
                                    parts.stream()
                                            .map(Interview::getDocumentGroupId)
                                            .filter(Objects::nonNull)
                                            .filter(groups::containsKey)
                                            .findFirst()
                                            .orElse(null);
                            return new InterviewRecord(
                                    session.getId().toString(),
                                    session.getTitle(),
                                    scores.getFirst().type(),
                                    scores,
                                    lower(session.getRunMode()),
                                    parts.stream().mapToInt(Interview::getQuestionCount).sum(),
                                    Math.round(session.getTotalScore().doubleValue()),
                                    groupId == null ? null : groupId.toString(),
                                    groupId == null ? null : groups.get(groupId),
                                    session.getStartedAt(),
                                    session.getVideoExpiresAt() == null
                                            ? null
                                            : date(session.getVideoExpiresAt()));
                        })
                .toList();
    }

    public List<ArchiveQuestion> questions(long memberId, boolean liked) {
        String condition =
                liked
                        ? "q.status = :status and exists (select l.id from QuestionLike l where"
                                + " l.question = q and l.id.userId = :member)"
                        : "q.authorId = :member and q.status <> :status";
        return em
                .createQuery(
                        """
select new com.likelion.answerfit.mypage.adapter.out.persistence.projection.ArchiveQuestionRow(
    q.id, q.major, c.name, q.content,
    (select count(l) from QuestionLike l where l.question = q),
    (select count(l) from QuestionLike l where l.question = q and l.id.userId = :member),
    q.authorId, q.status,
    (select count(r) from QuestionReport r where r.question = q and r.reporterId = :member),
    q.createdAt, q.reviewedAt, c.id)
from Question q left join q.category c where
"""
                                + condition
                                + " order by q.createdAt desc, q.id desc",
                        ArchiveQuestionRow.class)
                .setParameter("member", memberId)
                .setParameter("status", liked ? QuestionStatus.APPROVED : QuestionStatus.HIDDEN)
                .getResultList()
                .stream()
                .map(
                        row ->
                                new ArchiveQuestion(
                                        row.id().toString(),
                                        lower(row.major()),
                                        row.categoryName() == null ? "인성" : row.categoryName(),
                                        row.content(),
                                        row.likes(),
                                        row.memberLikes() > 0,
                                        Long.valueOf(memberId).equals(row.authorId()),
                                        lower(row.status()),
                                        row.memberReports() > 0,
                                        date(row.createdAt()),
                                        row.reviewedAt() == null
                                                        || row.status() != QuestionStatus.APPROVED
                                                ? null
                                                : date(row.reviewedAt()),
                                        null,
                                        row.categoryId() == null
                                                ? null
                                                : row.categoryId().toString(),
                                        row.reviewedAt() == null ? null : date(row.reviewedAt())))
                .toList();
    }

    public List<LikedAnswer> answers(long memberId) {
        return em
                .createQuery(
                        """
select q.id, s.id, q.questionText, s.startedAt, q.interviewType, e.totalScore
from InterviewQuestion q join q.session s
left join AnswerEvaluation e on e.question = q
    and e.status = com.likelion.answerfit.evaluation.entity.EvaluationStatus.DONE
where q.likedAt is not null and exists
    (select i.id from Interview i where i.session = s and i.usersId = :member)
order by q.likedAt desc, q.id desc
""",
                        Object[].class)
                .setParameter("member", memberId)
                .getResultList()
                .stream()
                .map(
                        row ->
                                new LikedAnswer(
                                        row[0].toString(),
                                        row[1].toString(),
                                        (String) row[2],
                                        date((Instant) row[3]),
                                        switch (lower(row[4])) {
                                            case "cs" -> "CS 면접";
                                            case "experience" -> "경험 면접";
                                            case "personality" -> "인성 면접";
                                            default -> "PT 면접";
                                        },
                                        row[5] == null ? null : ((Number) row[5]).longValue()))
                .toList();
    }

    public boolean likeAnswer(long memberId, long questionId, boolean liked) {
        var found =
                em.createQuery(
                                """
select q from InterviewQuestion q join q.session s where q.id = :id and exists
    (select i.id from Interview i where i.session = s and i.usersId = :member)
""",
                                InterviewQuestion.class)
                        .setParameter("member", memberId)
                        .setParameter("id", questionId)
                        .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                        .getResultStream()
                        .findFirst();
        if (found.isEmpty()) return false;
        var question = found.get();
        if (liked && question.getLikedAt() == null) question.like();
        if (!liked && question.getLikedAt() != null) question.unlike();
        return true;
    }

    private static String lower(Object value) {
        return value.toString().toLowerCase(Locale.ROOT);
    }

    private static String date(Instant instant) {
        return instant.atZone(KST).toLocalDate().toString();
    }
}
