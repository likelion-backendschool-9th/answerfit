package com.likelion.answerfit.question.admin.application.port.out;

import java.time.Instant;
import java.util.Optional;

import com.likelion.answerfit.question.admin.application.port.out.QuestionAnswerGenerator.Generated;
import com.likelion.answerfit.question.admin.application.port.out.QuestionAnswerGenerator.Request;

public interface AdminGenerationJobs {
    Optional<Claim> claim(Instant now);
    boolean isCurrent(Claim claim);
    void finish(Claim claim, Generated result, Instant retryAt, Instant now);

    record Claim(Request request, String token, int attempt) {}
}
