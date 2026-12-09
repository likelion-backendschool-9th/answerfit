package com.likelion.answerfit.question.admin.adapter.out.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionCommands.AnswerStatus;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionCommands.Source;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionCommands.Status;
import com.likelion.answerfit.question.admin.application.port.out.AdminQuestionStore;
import com.likelion.answerfit.question.admin.domain.AdminQuestionRules.Major;
import com.likelion.answerfit.question.entity.Question;
import com.likelion.answerfit.question.entity.QuestionKeyword;
import com.likelion.answerfit.question.entity.QuestionMajor;
import com.likelion.answerfit.question.repository.CategoryRepository;
import com.likelion.answerfit.question.repository.QuestionRepository;

@Repository
public class AdminQuestionPersistence implements AdminQuestionStore {

    private final QuestionRepository questions;
    private final CategoryRepository categories;
    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    public AdminQuestionPersistence(QuestionRepository questions, CategoryRepository categories,
            NamedParameterJdbcTemplate jdbc, PlatformTransactionManager transactions) {
        this.questions = questions;
        this.categories = categories;
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactions);
    }

    @Override
    public <T> T inTransaction(Supplier<T> work) {
        return transaction.execute(status -> work.get());
    }

    @Override
    public Optional<Snapshot> lockQuestion(long id) {
        return questions.findForUpdateById(id).map(AdminQuestionPersistence::snapshot);
    }

    @Override
    public Optional<Snapshot> lockQuestionIncludingDeleted(long id) {
        return jdbc.query("""
                select id, major, source, status, deleted_at, revision, input_revision, author_id, content
                from questions where id = :id for update
                """, Map.of("id", id), (rs, row) -> {
            Timestamp deleted = rs.getTimestamp("deleted_at");
            // 신고 처리는 상태와 관리자 이력에 남길 질문 내용만 읽는다. 답안·힌트·키워드는 비워 둔다
            return new Snapshot(id, Major.valueOf(rs.getString("major")), null,
                    new Fields(rs.getString("content"), null, null, List.of()),
                    Source.valueOf(rs.getString("source")), Status.valueOf(rs.getString("status")),
                    null, rs.getLong("revision"), rs.getLong("input_revision"), deleted == null ? null : deleted.toInstant(),
                    rs.getObject("author_id", Long.class));
        }).stream().findFirst();
    }

    @Override
    public Optional<Category> category(long id) {
        return categories.findById(id).map(value -> new Category(id, value.getName(), Major.valueOf(value.getMajor().name())));
    }

    @Override
    public Snapshot create(Major major, Long categoryId, Fields fields, long adminId) {
        Question question = Question.createByAdmin(QuestionMajor.valueOf(major.name()), categoryReference(categoryId),
                fields.content(), fields.modelAnswer(), fields.hint(), adminId);
        fields.keywords().forEach(question::addKeyword);
        return snapshot(questions.saveAndFlush(question));
    }

    @Override
    public Snapshot update(long id, Long categoryId, Fields fields) {
        Question question = writable(id);
        question.editByAdmin(categoryReference(categoryId), fields.content(), fields.modelAnswer(), fields.hint(),
                fields.keywords());
        return snapshot(question);
    }

    @Override
    public Snapshot restore(long id) {
        Question question = writable(id);
        question.restoreByAdmin();
        return snapshot(question);
    }

    @Override
    public void assignRubricUnit(long id, String unitId) {
        writable(id).assignRubricUnit(unitId);
    }

    @Override
    public Snapshot delete(long id) {
        Question question = writable(id);
        question.deleteByAdmin();
        return snapshot(question);
    }

    @Override
    public Snapshot hide(long id) {
        Question question = writable(id);
        question.hide();
        return snapshot(question);
    }

    @Override
    public Snapshot startGeneration(long id, Long approvingAdminId) {
        Question question = writable(id);
        if (approvingAdminId == null) question.startRegeneration();
        else question.approve(approvingAdminId);
        return snapshot(question);
    }

    @Override
    public Snapshot reject(long id, long adminId) {
        Question question = writable(id);
        question.reject(adminId);
        return snapshot(question);
    }

    @Override
    public long recordModeration(long questionId, boolean rejection, String reason, long adminId) {
        var keys = new GeneratedKeyHolder();
        jdbc.update("""
                insert into question_moderations (question_id, moderation_type, reason, moderator_id, created_at)
                values (:question, :type, :reason, :admin, :at)
                """, new MapSqlParameterSource(Map.of("question", questionId, "type", rejection ? "REJECT" : "REPORT",
                "reason", reason, "admin", adminId, "at", Timestamp.from(Instant.now()))), keys, new String[] {"id"});
        return java.util.Objects.requireNonNull(keys.getKey()).longValue();
    }

    @Override
    public Optional<Long> questionIdForReport(long reportId) {
        return jdbc.query("select question_id from question_reports where id = :id", Map.of("id", reportId),
                (rs, row) -> rs.getLong(1)).stream().findFirst();
    }

    @Override
    public List<Report> lockReports(long questionId, List<Long> ids) {
        var params = Map.of("ids", ids, "question", questionId);
        // 유효하지 않은 타 질문의 신고는 잠그지 않아 질문 간 잠금 역전을 피한다.
        var others = jdbc.query("""
                select id, question_id, status, reporter_id from question_reports
                where id in (:ids) and question_id <> :question
                """, params, AdminQuestionPersistence::report);
        if (!others.isEmpty()) {
            return jdbc.query("select id, question_id, status, reporter_id from question_reports where id in (:ids)",
                    params, AdminQuestionPersistence::report);
        }
        return jdbc.query("""
                select id, question_id, status, reporter_id from question_reports
                where id in (:ids) and question_id = :question order by id for update
                """, params, AdminQuestionPersistence::report);
    }

    private static Report report(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Report(rs.getLong("id"), rs.getLong("question_id"), "PENDING".equals(rs.getString("status")),
                rs.getLong("reporter_id"));
    }

    @Override
    public void finishReports(List<Long> ids, long moderationId, long adminId, boolean dismiss) {
        int updated = jdbc.update("""
                update question_reports set status = :status, moderation_id = :moderation, handled_by = :admin, handled_at = :at
                where id in (:ids) and status = 'PENDING'
                """, Map.of("status", dismiss ? "DISMISSED" : "ACCEPTED", "moderation", moderationId,
                "admin", adminId, "at", Timestamp.from(Instant.now()), "ids", ids));
        if (updated != ids.size()) throw new IllegalStateException("잠근 신고 집합이 변경되었습니다.");
    }

    @Override
    public long pendingReportCount(long questionId) {
        return jdbc.queryForObject("select count(*) from question_reports where question_id = :id and status = 'PENDING'",
                Map.of("id", questionId), Long.class);
    }

    private Question writable(long id) {
        return questions.findById(id).orElseThrow();
    }

    private com.likelion.answerfit.question.entity.Category categoryReference(Long id) {
        return id == null ? null : categories.getReferenceById(id);
    }

    private static Snapshot snapshot(Question question) {
        var category = question.getCategory();
        var answer = question.getModelAnswerStatus();
        return new Snapshot(question.getId(), Major.valueOf(question.getMajor().name()),
                category == null ? null : category.getId(),
                new Fields(question.getContent(), question.getModelAnswer(), question.getHint(),
                        question.getKeywords().stream().map(QuestionKeyword::getKeyword).toList()),
                Source.valueOf(question.getSource().name()), Status.valueOf(question.getStatus().name()),
                answer == null ? null : AnswerStatus.valueOf(answer.name()),
                question.getRevision(), question.getInputRevision(), question.getDeletedAt(), question.getAuthorId());
    }
}
