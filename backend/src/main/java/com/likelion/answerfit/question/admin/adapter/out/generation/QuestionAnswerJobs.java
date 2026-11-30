package com.likelion.answerfit.question.admin.adapter.out.generation;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.likelion.answerfit.question.admin.application.port.out.AdminAnswerQueue;
import com.likelion.answerfit.question.admin.application.port.out.AdminGenerationJobs;
import com.likelion.answerfit.question.admin.application.port.out.AdminQuestionStore.Snapshot;
import com.likelion.answerfit.question.admin.application.port.out.QuestionAnswerGenerator;
import com.likelion.answerfit.question.admin.application.port.out.QuestionAnswerGenerator.Request;
import com.likelion.answerfit.question.admin.application.port.out.QuestionAnswerGenerator.Generated;
import com.likelion.answerfit.question.entity.ModelAnswerStatus;
import com.likelion.answerfit.question.repository.QuestionRepository;

@Repository
public class QuestionAnswerJobs implements AdminAnswerQueue, AdminGenerationJobs {

    private final NamedParameterJdbcTemplate jdbc;
    private final QuestionRepository questions;
    private final ObjectProvider<QuestionAnswerGenerator> generator;
    private final TransactionTemplate transaction;

    public QuestionAnswerJobs(NamedParameterJdbcTemplate jdbc, QuestionRepository questions,
            ObjectProvider<QuestionAnswerGenerator> generator, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.questions = questions;
        this.generator = generator;
        this.transaction = new TransactionTemplate(transactions);
    }

    @Override
    public boolean available() {
        return generator.getIfAvailable() != null;
    }

    @Override
    public String enqueue(Snapshot question) {
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                insert into question_answer_jobs
                    (id, question_id, input_revision, major, category_id, content, hint, status, attempts, available_at)
                values (:id, :question, :revision, :major, :category, :content, :hint, 'READY', 0, :now)
                """, new MapSqlParameterSource().addValue("id", id).addValue("question", question.id())
                .addValue("revision", question.inputRevision()).addValue("major", question.major().name())
                .addValue("category", question.categoryId()).addValue("content", question.fields().content())
                .addValue("hint", question.fields().hint()).addValue("now", Timestamp.from(Instant.now())));
        return id;
    }

    @Override
    public Optional<Claim> claim(Instant now) {
        return transaction.execute(transactionStatus -> {
            List<Claim> candidates = jdbc.query("""
                    select id, question_id, input_revision, major, category_id, content, hint, attempts
                    from question_answer_jobs where status in ('READY','RUNNING') and available_at <= :now
                    order by available_at, id limit 1 for update skip locked
                    """, Map.of("now", Timestamp.from(now)), (rs, row) -> new Claim(
                    new Request(rs.getString("id"), rs.getLong("question_id"), rs.getLong("input_revision"),
                            rs.getString("major"), rs.getObject("category_id", Long.class), rs.getString("content"),
                            rs.getString("hint")), UUID.randomUUID().toString(), rs.getInt("attempts") + 1));
            if (candidates.isEmpty()) return Optional.empty();
            Claim claim = candidates.getFirst();
            jdbc.update("""
                    update question_answer_jobs set status = 'RUNNING', attempts = :attempts, lease_token = :token,
                        available_at = :until where id = :id
                    """, Map.of("attempts", claim.attempt(), "token", claim.token(), "id", claim.request().generationId(),
                    "until", Timestamp.from(now.plusSeconds(120))));
            return Optional.of(claim);
        });
    }

    @Override
    public void finish(Claim claim, Generated result, Instant retryAt, Instant now) {
        transaction.executeWithoutResult(transactionStatus -> {
            var question = questions.findForUpdateById(claim.request().questionId());
            var owned = jdbc.query("""
                    select id from question_answer_jobs where id = :id and status = 'RUNNING'
                    and lease_token = :token for update
                    """, Map.of("id", claim.request().generationId(), "token", claim.token()), (rs, row) -> rs.getString(1));
            if (owned.isEmpty()) return;
            if (question.isEmpty() || question.get().getInputRevision() != claim.request().inputRevision()
                    || question.get().getModelAnswerStatus() != ModelAnswerStatus.PENDING) {
                setStatus(claim, "STALE", now);
            } else if (result != null) {
                question.get().completeGeneratedAnswer(result.answer(), result.keywords());
                setStatus(claim, "DONE", now);
            } else if (retryAt != null) {
                setStatus(claim, "READY", retryAt);
            } else {
                question.get().failModelAnswer();
                setStatus(claim, "FAILED", now);
            }
        });
    }

    @Override
    public boolean isCurrent(Claim claim) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from questions where id = :question and input_revision = :revision
                    and deleted_at is null and model_answer_status = 'PENDING')
                """, Map.of("question", claim.request().questionId(), "revision", claim.request().inputRevision()), Boolean.class));
    }

    private void setStatus(Claim claim, String status, Instant at) {
        jdbc.update("""
                update question_answer_jobs set status = :status, lease_token = null, available_at = :at where id = :id
                """, Map.of("id", claim.request().generationId(), "status", status, "at", Timestamp.from(at)));
    }

}
