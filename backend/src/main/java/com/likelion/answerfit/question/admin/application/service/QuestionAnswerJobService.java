package com.likelion.answerfit.question.admin.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.function.Supplier;

import com.likelion.answerfit.question.admin.application.port.in.RunQuestionAnswerJob;
import com.likelion.answerfit.question.admin.application.port.out.AdminGenerationJobs;
import com.likelion.answerfit.question.admin.application.port.out.AdminGenerationJobs.Claim;
import com.likelion.answerfit.question.admin.application.port.out.QuestionAnswerGenerator;
import com.likelion.answerfit.question.admin.application.port.out.QuestionAnswerGenerator.Generated;
import com.likelion.answerfit.question.admin.domain.AdminQuestionRules;

public final class QuestionAnswerJobService implements RunQuestionAnswerJob {

    private static final int MAX_ATTEMPTS = 3;
    private final AdminGenerationJobs jobs;
    private final Supplier<QuestionAnswerGenerator> generators;
    private final Clock clock;

    public QuestionAnswerJobService(AdminGenerationJobs jobs, Supplier<QuestionAnswerGenerator> generators, Clock clock) {
        this.jobs = jobs;
        this.generators = generators;
        this.clock = clock;
    }

    @Override
    public void runNext() {
        QuestionAnswerGenerator generator = generators.get();
        if (generator == null) return;
        jobs.claim(clock.instant()).ifPresent(claim -> run(claim, generator));
    }

    private void run(Claim claim, QuestionAnswerGenerator generator) {
        if (claim.attempt() > MAX_ATTEMPTS || !jobs.isCurrent(claim)) {
            jobs.finish(claim, null, null, clock.instant());
            return;
        }
        Generated result;
        try {
            var raw = generator.generate(claim.request());
            result = raw == null ? null : new Generated(AdminQuestionRules.modelAnswer(raw.answer()),
                    AdminQuestionRules.keywords(raw.keywords()));
        } catch (QuestionAnswerGenerator.GenerationFailure failure) {
            Instant now = clock.instant();
            Instant retryAt = failure.retryable() && claim.attempt() < MAX_ATTEMPTS
                    ? now.plusSeconds(15L * claim.attempt()) : null;
            jobs.finish(claim, null, retryAt, now);
            return;
        } catch (AdminQuestionRules.RuleViolation rejected) {
            jobs.finish(claim, null, null, clock.instant());
            return;
        }
        jobs.finish(claim, result, null, clock.instant());
    }
}
