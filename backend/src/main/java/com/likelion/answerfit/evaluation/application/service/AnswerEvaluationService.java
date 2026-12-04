package com.likelion.answerfit.evaluation.application.service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import com.likelion.answerfit.evaluation.application.port.in.AnswerEvaluationUseCase;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationClient;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationClient.EvaluationFailure;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationClient.ThreadInput;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationClient.Turn;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationJobs;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationJobs.SectionClaim;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationJobs.ThreadClaim;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.interview.entity.InterviewType;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;

import tools.jackson.databind.node.ObjectNode;

@Slf4j
public final class AnswerEvaluationService implements AnswerEvaluationUseCase {

    static final int MAX_ATTEMPTS = 3;
    private static final long RETRY_DELAY_SECONDS = 15;
    private static final String NOT_JUDGED = "답변 판정을 받지 못해 이 질문은 평가하지 않았어요.";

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
        // 섹션 점수가 일시 오류로 실패하면 이번 주기를 끝낸다. 바로 다시 고르면 AI 서버가 내려간 동안 쉬지 않고 부른다.
        return jobs.nextSection().map(claim -> score(claim, client)).orElse(false);
    }

    private void evaluate(ThreadClaim claim, EvaluationClient client) {
        // 작업 중 서버가 꺼져 작업 기한이 지난 것도 시도 횟수에 들어간다.
        if (claim.attempt() > MAX_ATTEMPTS) {
            jobs.fail(claim, "평가를 여러 번 시도했지만 끝내지 못했어요.");
            return;
        }
        if (claim.input() == null) {
            jobs.complete(claim, null, null);
            return;
        }
        ThreadInput input;
        try {
            input = fillJudgments(claim, client);
        } catch (EvaluationFailure failure) {
            // 다시 판정도 못 하면 이 질문만 평가하지 않고 회차는 계속 집계한다.
            if (failure.retryable() && claim.attempt() < MAX_ATTEMPTS) {
                jobs.retryAt(claim, clock.instant().plusSeconds(RETRY_DELAY_SECONDS * claim.attempt()));
            } else {
                jobs.skip(claim, NOT_JUDGED);
            }
            return;
        }
        if (input == null) return;
        try {
            JsonNode result = client.evaluateThread(input);
            jobs.complete(claim, result, experienceFit(input, result, client));
        } catch (EvaluationFailure failure) {
            if (failure.retryable() && claim.attempt() < MAX_ATTEMPTS) {
                jobs.retryAt(claim, clock.instant().plusSeconds(RETRY_DELAY_SECONDS * claim.attempt()));
            } else {
                jobs.fail(claim, failure.getMessage());
            }
        }
    }

    /** 점수에 넣지 않으므로 실패해도 다시 시도하지 않고 적합도 없이 결과를 저장한다. 판정한 스레드만 본다. */
    private JsonNode experienceFit(ThreadInput input, JsonNode result, EvaluationClient client) {
        if (input.experiences().isEmpty() || !"DONE".equals(result.path("status").asString(null))) return null;
        try {
            return client.judgeExperienceFit(input);
        } catch (EvaluationFailure failure) {
            log.warn("경험 적합도를 판정하지 못했어요. questionId={} reason={}", input.mainQuestionId(), failure.getMessage());
            return null;
        }
    }

    /**
     * CS 스레드 판정은 사전 검사를 통과한 턴마다 턴 판정이 있어야 한다. 턴 점검이 시간 초과·실패해 빠진 판정을
     * 다시 받아 저장한다. 다시 받은 결과가 사전 검사에 걸리면 그 결과를 그대로 쓴다.
     * 저장 전에 소유권·회차 상태가 바뀌었으면 null로 돌려 이후 AI 호출을 중단한다.
     */
    private ThreadInput fillJudgments(ThreadClaim claim, EvaluationClient client) throws EvaluationFailure {
        ThreadInput input = claim.input();
        if (input.type() != InterviewType.CS) return input;
        List<Turn> turns = new ArrayList<>(input.turns());
        boolean changed = false;
        for (int index = 0; index < turns.size(); index++) {
            Turn turn = turns.get(index);
            boolean passed = turn.precheck() == null || "VALID".equals(turn.precheck());
            if (!passed || turn.meta().hasNonNull("judgment")) continue;
            var judged = client.judgeCsTurn(UUID.randomUUID().toString(), input.companyType(),
                    input.bank(), turns.subList(0, index + 1));
            ObjectNode meta = (ObjectNode) turn.meta().deepCopy();
            meta.set("judgment", judged.judgment());
            meta.set("similarity", judged.similarity());
            if (!jobs.saveJudgment(claim, turn.questionId(), judged.precheck(), meta)) return null;
            turns.set(index, new Turn(turn.questionId(), turn.main(), turn.text(), turn.answerText(), judged.precheck(), meta));
            changed = true;
        }
        return changed ? new ThreadInput(input.requestId(), input.type(), input.companyType(), input.mainQuestionId(),
                input.intent(), turns, input.bank(), input.hasJobDescription(), input.coreValues(), input.experiences(),
                input.pt()) : input;
    }

    /** 기록했거나 회차를 실패로 바꿨으면 true, 일시 오류로 다음 주기에 다시 할 일이면 false */
    private boolean score(SectionClaim claim, EvaluationClient client) {
        if (claim.input() == null) {
            jobs.recordSection(claim, null);
            return true;
        }
        try {
            jobs.recordSection(claim, client.scoreSection(claim.input()));
            return true;
        } catch (EvaluationFailure failure) {
            // 섹션 점수는 LLM을 쓰지 않아 잘못된 요청은 다시 보내도 실패한다.
            if (failure.retryable()) return false;
            jobs.failSession(claim.sessionId());
            return true;
        }
    }

    @Override
    public void retry(long memberId, long sessionId) {
        if (members.getMe(memberId).isSuspended()) throw new CustomException(ErrorCode.SUSPENDED);
        switch (jobs.retry(memberId, sessionId)) {
            case NOT_OWNED -> throw new CustomException(ErrorCode.FORBIDDEN);
            case NOT_FAILED -> throw new CustomException(ErrorCode.INTERVIEW_STATE_CONFLICT, "분석에 실패한 면접만 다시 분석할 수 있어요.");
            case RETRIED -> { }
        }
    }
}
