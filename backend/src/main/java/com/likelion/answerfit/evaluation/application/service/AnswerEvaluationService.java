package com.likelion.answerfit.evaluation.application.service;

import java.time.Clock;
import java.util.function.Supplier;

import com.likelion.answerfit.evaluation.application.port.in.AnswerEvaluationUseCase;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationClient;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationClient.EvaluationFailure;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationJobs;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationJobs.SectionClaim;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationJobs.ThreadClaim;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;

public final class AnswerEvaluationService implements AnswerEvaluationUseCase {

    static final int MAX_ATTEMPTS = 3;
    private static final long RETRY_DELAY_SECONDS = 15;

    private final EvaluationJobs jobs;
    private final Supplier<EvaluationClient> clients;
    private final MemberUseCase members;
    private final Clock clock;

    public AnswerEvaluationService(EvaluationJobs jobs, Supplier<EvaluationClient> clients, MemberUseCase members,
            Clock clock) {
        this.jobs = jobs;
        this.clients = clients;
        this.members = members;
        this.clock = clock;
    }

    @Override
    public boolean runOnce() {
        EvaluationClient client = clients.get();
        if (client == null) return false;
        jobs.prepare();
        var thread = jobs.claimThread(clock.instant());
        if (thread.isPresent()) {
            evaluate(thread.get(), client);
            return true;
        }
        var section = jobs.nextSection();
        section.ifPresent(claim -> score(claim, client));
        return section.isPresent();
    }

    private void evaluate(ThreadClaim claim, EvaluationClient client) {
        // 작업 중 서버가 꺼져 작업 기한이 지난 것도 시도 횟수에 들어간다.
        if (claim.attempt() > MAX_ATTEMPTS) {
            jobs.fail(claim, "평가를 여러 번 시도했지만 끝내지 못했어요.");
            return;
        }
        if (claim.input() == null) {
            jobs.complete(claim, null);
            return;
        }
        try {
            jobs.complete(claim, client.evaluateThread(claim.input()));
        } catch (EvaluationFailure failure) {
            if (failure.retryable() && claim.attempt() < MAX_ATTEMPTS) {
                jobs.retryAt(claim, clock.instant().plusSeconds(RETRY_DELAY_SECONDS * claim.attempt()));
            } else {
                jobs.fail(claim, failure.getMessage());
            }
        }
    }

    private void score(SectionClaim claim, EvaluationClient client) {
        if (claim.input() == null) {
            jobs.recordSection(claim, null);
            return;
        }
        try {
            jobs.recordSection(claim, client.scoreSection(claim.input()));
        } catch (EvaluationFailure failure) {
            // 섹션 점수는 LLM을 쓰지 않아 같은 요청이 다시 실패한다. 일시 오류는 다음 실행에서 다시 시도한다.
            if (!failure.retryable()) jobs.failSession(claim.sessionId());
        }
    }

    @Override
    public void retry(long memberId, long sessionId) {
        if (members.getMe(memberId).isSuspended()) throw new CustomException(ErrorCode.SUSPENDED);
        switch (jobs.retry(memberId, sessionId)) {
            case NOT_OWNED -> throw new CustomException(ErrorCode.FORBIDDEN);
            case NOT_FAILED -> throw new CustomException(ErrorCode.INVALID_INPUT, "분석에 실패한 면접만 다시 분석할 수 있어요.");
            case RETRIED -> { }
        }
    }
}
