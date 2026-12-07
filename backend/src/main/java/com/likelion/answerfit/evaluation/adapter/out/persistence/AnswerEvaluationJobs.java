package com.likelion.answerfit.evaluation.adapter.out.persistence;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.likelion.answerfit.document.entity.CompetencyKind;
import com.likelion.answerfit.document.entity.DocType;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationClient.Bank;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationClient.PtContext;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationClient.SectionInput;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationClient.ThreadInput;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationClient.Turn;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationJobs;
import com.likelion.answerfit.evaluation.entity.AnswerEvaluation;
import com.likelion.answerfit.evaluation.entity.AnswerExperienceFit;
import com.likelion.answerfit.evaluation.entity.EvaluationStatus;
import com.likelion.answerfit.experience.application.port.out.ExperiencePort;
import com.likelion.answerfit.interview.adapter.out.persistence.InterviewProgressPersistence;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.RegisteredExperience;
import com.likelion.answerfit.interview.entity.CompanyType;
import com.likelion.answerfit.interview.entity.Interview;
import com.likelion.answerfit.interview.entity.InterviewPt;
import com.likelion.answerfit.interview.entity.InterviewPtArticle;
import com.likelion.answerfit.interview.entity.InterviewQuestion;
import com.likelion.answerfit.interview.entity.InterviewSession;
import com.likelion.answerfit.interview.entity.InterviewType;
import com.likelion.answerfit.interview.entity.SessionStatus;
import com.likelion.answerfit.question.entity.Question;
import com.likelion.answerfit.question.entity.QuestionKeyword;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@Repository
public class AnswerEvaluationJobs implements EvaluationJobs {

    // 작업 중 서버가 꺼지면 이 시간이 지난 뒤 다른 작업이 이어받는다. AI 호출 제한(공기업 PT 250초, 그 밖 100초)보다 길다.
    private static final long LEASE_SECONDS = 300;
    private static final String NO_ANSWER = "답변이 없어 평가하지 않았어요.";

    private final NamedParameterJdbcTemplate jdbc;
    private final EntityManager em;
    private final TransactionTemplate transaction;
    private final JsonMapper json;
    private final ExperiencePort experiences;

    public AnswerEvaluationJobs(NamedParameterJdbcTemplate jdbc, EntityManager em,
            PlatformTransactionManager transactions, JsonMapper json, ExperiencePort experiences) {
        this.jdbc = jdbc;
        this.em = em;
        this.transaction = new TransactionTemplate(transactions);
        this.json = json;
        this.experiences = experiences;
    }

    @Override
    public void prepare() {
        try {
            transaction.executeWithoutResult(status -> em.createQuery("""
                    select q from InterviewQuestion q where q.session.status = :analyzing
                    and not exists (select e from AnswerEvaluation e where e.question = q)
                    """, InterviewQuestion.class).setParameter("analyzing", SessionStatus.ANALYZING)
                    .getResultList().forEach(question -> em.persist(new AnswerEvaluation(question))));
        } catch (DataIntegrityViolationException createdByAnotherWorker) {
            // 다른 작업이 같은 행을 먼저 만들었다. 다음 실행에서 남은 행을 만든다.
        }
    }

    @Override
    public Optional<ThreadClaim> claimThread(Instant now) {
        return transaction.execute(status -> {
            var rows = jdbc.query("""
                    select e.question_id, e.attempts from answer_evaluations e
                    where e.status in ('PENDING', 'RUNNING') and e.available_at <= :now
                    and exists (select 1 from interview_questions q join interview_sessions s on s.id = q.session_id
                        where q.id = e.question_id and q.main_question_id is null
                        and s.status = 'ANALYZING' and s.deleted_at is null)
                    order by e.available_at, e.question_id limit 1 for update skip locked
                    """, Map.of("now", Timestamp.from(now)),
                    (rs, row) -> new long[] {rs.getLong("question_id"), rs.getInt("attempts") + 1});
            if (rows.isEmpty()) return Optional.<ThreadClaim>empty();
            long id = rows.getFirst()[0];
            int attempt = (int) rows.getFirst()[1];
            String token = UUID.randomUUID().toString();
            jdbc.update("""
                    update answer_evaluations set status = 'RUNNING', attempts = :attempt, lease_token = :token,
                        available_at = :until where question_id = :id
                    """, Map.of("attempt", attempt, "token", token, "id", id,
                    "until", Timestamp.from(now.plusSeconds(LEASE_SECONDS))));
            return Optional.of(new ThreadClaim(id, token, attempt, input(id, token)));
        });
    }

    private ThreadInput input(long mainId, String token) {
        var main = em.find(InterviewQuestion.class, mainId);
        if (main.getAnsweredAt() == null) return null;
        var session = main.getSession();
        var section = section(session.getId(), main.getInterviewType());
        List<Turn> turns = new ArrayList<>();
        turns.add(turn(main));
        followUps(mainId).stream().filter(q -> q.getAnsweredAt() != null).map(this::turn).forEach(turns::add);
        Bank bank = main.getInterviewType() == InterviewType.CS ? bank(main.getBankQuestionId()) : null;
        boolean hasJobDescription = section != null && section.getDocumentGroupId() != null && em.createQuery("""
                select count(d) from Document d where d.documentGroup.id = :group and d.docType = :type
                and d.deletedAt is null
                """, Long.class).setParameter("group", section.getDocumentGroupId())
                .setParameter("type", DocType.JOB_DESCRIPTION).getSingleResult() > 0;
        return new ThreadInput(token, main.getInterviewType(), session.getCompanyType(), mainId, main.getIntent(),
                turns, bank, hasJobDescription, Stream.concat(session.getCoreValues().stream(), coreValues(section).stream()).distinct().toList(), registeredExperiences(main, section),
                main.getInterviewType() == InterviewType.PT ? pt(session.getId(), main) : null);
    }

    private PtContext pt(long sessionId, InterviewQuestion presentation) {
        var pt = em.find(InterviewPt.class, sessionId);
        var article = em.find(InterviewPtArticle.class, pt.getSelectedArticleId());
        int seconds = presentation.getAnswerSeconds() == null ? 0 : presentation.getAnswerSeconds();
        return new PtContext(article.getTitle(), article.getSummary(), article.getPress(),
                pt.getMemo() == null ? "" : pt.getMemo(), article.getTaskId(), seconds);
    }

    /** 경험 적합도는 사기업 경험 면접에서 등록 경험이 있는 회원만 본다(#140). */
    private List<RegisteredExperience> registeredExperiences(InterviewQuestion main, Interview section) {
        if (section == null || main.getInterviewType() != InterviewType.EXPERIENCE
                || main.getSession().getCompanyType() != CompanyType.PRIVATE) return List.of();
        return experiences.findRecentByUserId(section.getUsersId(), InterviewProgressPersistence.MAX_EXPERIENCES)
                .stream().map(InterviewProgressPersistence::registered).toList();
    }

    /** 서류 그룹의 직무기술서에서 뽑은 회사 핵심가치(#108). 인성 판정이 가치 정합을 볼 때 쓴다. */
    private List<String> coreValues(Interview section) {
        if (section == null || section.getDocumentGroupId() == null) return List.of();
        return em.createQuery("""
                select c.name from DocumentCompetency c where c.document.documentGroup.id = :group
                and c.document.deletedAt is null and c.kind = :kind order by c.document.id, c.sortOrder
                """, String.class).setParameter("group", section.getDocumentGroupId())
                .setParameter("kind", CompetencyKind.CORE_VALUE).getResultList().stream().distinct().toList();
    }

    private Turn turn(InterviewQuestion question) {
        JsonNode meta = question.getRubricMeta() == null ? json.createObjectNode() : json.readTree(question.getRubricMeta());
        return new Turn(question.getId(), question.isMain(), question.getQuestionText(), question.getAnswerText(),
                question.getAnswerPrecheck(), meta);
    }

    private Bank bank(Long questionId) {
        var question = questionId == null ? null : em.find(Question.class, questionId);
        if (question == null) return new Bank("", "", List.of());
        return new Bank(question.getCategory() == null ? "" : question.getCategory().getName(),
                question.getModelAnswer() == null ? "" : question.getModelAnswer(),
                question.getKeywords().stream().map(QuestionKeyword::getKeyword).toList());
    }

    @Override
    public void complete(ThreadClaim claim, JsonNode result, JsonNode fit) {
        complete(claim, result, fit, NO_ANSWER, false);
    }

    @Override
    public void skip(ThreadClaim claim, String message) {
        complete(claim, null, null, message, true);
    }

    @Override
    public boolean saveJudgment(ThreadClaim claim, long questionId, String precheck, JsonNode meta) {
        return Boolean.TRUE.equals(transaction.execute(status -> {
            if (!owns(claim)) return false;
            var main = em.find(AnswerEvaluation.class, claim.mainQuestionId());
            if (!analyzing(main.getQuestion().getSession())) return false;
            var question = em.find(InterviewQuestion.class, questionId);
            if (question == null || !(question.getId().equals(claim.mainQuestionId())
                    || (question.getMainQuestion() != null && question.getMainQuestion().getId().equals(claim.mainQuestionId())))) return false;
            question.recordAiMeta(precheck, json.writeValueAsString(meta));
            return true;
        }));
    }

    /** result가 null이면 점수 없이 message를 남긴다. */
    private void complete(ThreadClaim claim, JsonNode result, JsonNode fit, String message, boolean missingJudgment) {
        transaction.executeWithoutResult(status -> {
            if (!owns(claim)) return;
            var main = em.find(AnswerEvaluation.class, claim.mainQuestionId());
            if (!analyzing(main.getQuestion().getSession())) return;
            if (result == null) {
                main.complete(null, null, null, message, List.of(), null, null, List.of(), List.of(), null, null);
                if (missingJudgment) main.markMissingCsJudgment();
            } else {
                complete(main, result, true);
                ObjectNode stored = ((ObjectNode) result.deepCopy());
                stored.remove("requestId");
                main.recordThreadResult(result.path("rubricVersion").asString(null), json.writeValueAsString(stored));
                if (fit != null) recordFit(main.getQuestion(), fit);
            }
            for (var question : followUps(claim.mainQuestionId())) {
                var evaluation = em.find(AnswerEvaluation.class, question.getId());
                if (evaluation == null) {
                    evaluation = new AnswerEvaluation(question);
                    em.persist(evaluation);
                }
                if (evaluation.getStatus() == EvaluationStatus.DONE) continue;
                if (evaluation.getStatus() != EvaluationStatus.RUNNING) evaluation.start();
                // 꼬리질문은 메인 질문과 한 스레드로 판정하므로 같은 점수와 코멘트를 보여 준다.
                if (result == null) {
                    evaluation.complete(null, null, null, message, List.of(), null, null, List.of(), List.of(), null, null);
                    if (missingJudgment) evaluation.markMissingCsJudgment();
                } else {
                    complete(evaluation, result, false);
                }
            }
        });
    }

    private void recordFit(InterviewQuestion question, JsonNode fit) {
        // 판정하는 동안 경험을 지웠으면 그 ID는 비운다.
        List<Long> sent = new ArrayList<>();
        for (String key : new String[] {"usedExperienceId", "recommendedExperienceId"}) {
            if (fit.path(key).isNumber()) sent.add(fit.path(key).asLong());
        }
        List<Long> existing = sent.isEmpty() ? List.of() : jdbc.queryForList(
                "select id from experiences where id in (:ids)", Map.of("ids", sent), Long.class);
        var row = em.find(AnswerExperienceFit.class, question.getId());
        if (row == null) {
            row = new AnswerExperienceFit(question);
            em.persist(row);
        }
        row.record(existingId(fit.path("usedExperienceId"), existing), fit.path("fitLevel").asString(null),
                existingId(fit.path("recommendedExperienceId"), existing), blankToNull(fit.path("fitComment")),
                blankToNull(fit.path("mismatchComment")));
    }

    private static Long existingId(JsonNode value, List<Long> existing) {
        return value.isNumber() && existing.contains(value.asLong()) ? value.asLong() : null;
    }

    private static String blankToNull(JsonNode value) {
        String text = value.asString("");
        return text.isBlank() ? null : text;
    }

    private static void complete(AnswerEvaluation evaluation, JsonNode result, boolean main) {
        JsonNode scores = result.path("scores");
        JsonNode feedback = result.path("feedback");
        JsonNode keywords = result.path("keywords");
        JsonNode llm = result.path("llm");
        String tip = feedback.path("interviewerTip").asString("");
        evaluation.complete(score(scores.path("jobScore")), null, score(scores.path("totalScore")),
                feedback.path("summary").asString(null), strings(feedback.path("studyKeywords")),
                tip.isBlank() ? feedback.path("betterAnswerDirection").asString(null) : tip, null,
                main ? strings(keywords.path("missing")) : List.of(), main ? strings(keywords.path("matched")) : List.of(),
                cut(llm.path("model").asString(null), 50), cut(llm.path("promptVersion").asString(null), 30));
    }

    private static Short score(JsonNode value) {
        return value.isNumber() ? (short) Math.round(value.asDouble()) : null;
    }

    private static List<String> strings(JsonNode array) {
        List<String> values = new ArrayList<>();
        array.forEach(item -> values.add(item.asString()));
        return values;
    }

    private static String cut(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    @Override
    public void retryAt(ThreadClaim claim, Instant at) {
        jdbc.update("""
                update answer_evaluations set status = 'PENDING', lease_token = null, available_at = :at
                where question_id = :id and lease_token = :token and status = 'RUNNING'
                """, Map.of("id", claim.mainQuestionId(), "token", claim.token(), "at", Timestamp.from(at)));
    }

    @Override
    public void fail(ThreadClaim claim, String message) {
        transaction.executeWithoutResult(status -> {
            if (!owns(claim)) return;
            var main = em.find(AnswerEvaluation.class, claim.mainQuestionId());
            var session = main.getQuestion().getSession();
            if (!analyzing(session)) return;
            main.fail(message);
            session.failAnalysis();
        });
    }

    private boolean owns(ThreadClaim claim) {
        return !jdbc.query("""
                select question_id from answer_evaluations where question_id = :id and lease_token = :token
                and status = 'RUNNING' for update
                """, Map.of("id", claim.mainQuestionId(), "token", claim.token()), (rs, row) -> rs.getLong(1)).isEmpty();
    }

    /** 취소·삭제되었거나 이미 실패한 회차에는 늦게 온 결과를 저장하지 않는다. */
    private boolean analyzing(InterviewSession session) {
        // 삭제 필터가 붙은 세션 프록시를 초기화하기 전에 실제 행을 검사하고 잠근다.
        var rows = jdbc.queryForList("""
                select id from interview_sessions where id = :id and status = 'ANALYZING'
                and deleted_at is null for update
                """, Map.of("id", session.getId()), Long.class);
        if (rows.isEmpty()) return false;
        em.refresh(session);
        return true;
    }

    @Override
    public Optional<SectionClaim> nextSection() {
        return transaction.execute(status -> {
            var sessions = jdbc.queryForList("""
                    select s.id from interview_sessions s where s.status = 'ANALYZING' and s.deleted_at is null
                    and not exists (select 1 from interview_questions q
                        left join answer_evaluations e on e.question_id = q.id
                        where q.session_id = s.id and (e.status is null or e.status <> 'DONE'))
                    order by s.id limit 1
                    """, Map.of(), Long.class);
            if (sessions.isEmpty()) return Optional.<SectionClaim>empty();
            long sessionId = sessions.getFirst();
            var pending = em.createQuery("""
                    select i from Interview i where i.session.id = :id and i.analyzedAt is null order by i.sectionOrder
                    """, Interview.class).setParameter("id", sessionId).setMaxResults(1).getResultList();
            if (pending.isEmpty()) {
                // 섹션을 모두 기록한 뒤 회차 완료 전에 멈췄던 경우다.
                completeSession(em.find(InterviewSession.class, sessionId));
                return Optional.<SectionClaim>empty();
            }
            var section = pending.getFirst();
            List<JsonNode> threads = em.createQuery("""
                    select e.threadResult from AnswerEvaluation e where e.question.session.id = :id
                    and e.question.interviewType = :type and e.question.mainQuestion is null and e.threadResult is not null
                    order by e.question.seq
                    """, String.class).setParameter("id", sessionId).setParameter("type", section.getInterviewType())
                    .getResultList().stream().map(json::readTree).toList();
            var session = section.getSession();
            SectionInput input = threads.isEmpty() ? null : new SectionInput(UUID.randomUUID().toString(),
                    section.getInterviewType(), session.getCompanyType(),
                    threads.getFirst().path("rubricVersion").asString(), threads);
            return Optional.of(new SectionClaim(sessionId, section.getId(), input));
        });
    }

    @Override
    public void recordSection(SectionClaim claim, JsonNode result) {
        transaction.executeWithoutResult(status -> {
            var session = em.find(InterviewSession.class, claim.sessionId());
            if (session == null || !analyzing(session)) return;
            var section = em.find(Interview.class, claim.interviewId());
            if (section.getAnalyzedAt() != null) return;
            section.recordResult(result == null ? null : decimal(result.path("avgAnswerScore"), 2),
                    average("gazeScore", claim, section, 2), average("answerSeconds", claim, section, 1),
                    result == null ? null : decimal(result.path("sectionTotal"), 2));
            em.flush();
            boolean done = em.createQuery("""
                    select count(i) from Interview i where i.session.id = :id and i.analyzedAt is null
                    """, Long.class).setParameter("id", claim.sessionId()).getSingleResult() == 0;
            if (done) completeSession(session);
        });
    }

    private BigDecimal average(String field, SectionClaim claim, Interview section, int scale) {
        Double value = em.createQuery("select avg(q." + field + ") from InterviewQuestion q where q.session.id = :id "
                + "and q.interviewType = :type and q.answeredAt is not null", Double.class)
                .setParameter("id", claim.sessionId()).setParameter("type", section.getInterviewType())
                .getSingleResult();
        return value == null ? null : BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP);
    }

    private static BigDecimal decimal(JsonNode value, int scale) {
        return value.isNumber() ? value.decimalValue().setScale(scale, RoundingMode.HALF_UP) : null;
    }

    /** 회차 점수는 값이 있는 섹션 점수의 평균이다. */
    private void completeSession(InterviewSession session) {
        var totals = em.createQuery("""
                select i.totalScore from Interview i where i.session.id = :id and i.totalScore is not null
                """, BigDecimal.class).setParameter("id", session.getId()).getResultList();
        BigDecimal total = totals.isEmpty() ? null : totals.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(totals.size()), 2, RoundingMode.HALF_UP);
        session.complete(total);
    }

    @Override
    public void failSession(long sessionId) {
        transaction.executeWithoutResult(status -> {
            var session = em.find(InterviewSession.class, sessionId);
            if (session != null && analyzing(session)) session.failAnalysis();
        });
    }

    @Override
    public RetryResult retry(long memberId, long sessionId) {
        return transaction.execute(status -> {
            boolean owned = em.createQuery("""
                    select count(i) from Interview i where i.session.id = :id and i.usersId = :member
                    """, Long.class).setParameter("id", sessionId).setParameter("member", memberId).getSingleResult() > 0;
            var session = owned ? em.find(InterviewSession.class, sessionId, LockModeType.PESSIMISTIC_WRITE) : null;
            if (session == null) return RetryResult.NOT_OWNED;
            if (session.getStatus() != SessionStatus.ANALYSIS_FAILED) return RetryResult.NOT_FAILED;
            session.retryAnalysis();
            jdbc.update("""
                    update interview set analyzed_at = null, avg_answer_score = null, avg_gaze_score = null,
                        avg_answer_seconds = null, total_score = null where session_id = :id
                        and interview_type in (select q.interview_type from interview_questions q
                            join answer_evaluations e on e.question_id = q.id where q.session_id = :id
                            and (e.status = 'FAILED' or e.error_message = :missing))
                    """, Map.of("id", sessionId, "missing", AnswerEvaluation.MISSING_CS_JUDGMENT));
            jdbc.update("""
                    update answer_evaluations set status = 'PENDING', attempts = 0, lease_token = null,
                        error_message = null, available_at = :now
                    where (status = 'FAILED' or (status = 'DONE' and error_message = :missing))
                    and question_id in (select id from interview_questions where session_id = :id)
                    """, Map.of("id", sessionId, "now", Timestamp.from(Instant.now()), "missing", AnswerEvaluation.MISSING_CS_JUDGMENT));
            return RetryResult.RETRIED;
        });
    }

    private Interview section(long sessionId, InterviewType type) {
        return em.createQuery("select i from Interview i where i.session.id = :id and i.interviewType = :type",
                Interview.class).setParameter("id", sessionId).setParameter("type", type)
                .getResultStream().findFirst().orElse(null);
    }

    private List<InterviewQuestion> followUps(long mainId) {
        return em.createQuery("select q from InterviewQuestion q where q.mainQuestion.id = :id order by q.seq",
                InterviewQuestion.class).setParameter("id", mainId).getResultList();
    }
}
