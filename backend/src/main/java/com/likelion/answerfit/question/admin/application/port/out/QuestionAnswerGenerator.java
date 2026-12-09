package com.likelion.answerfit.question.admin.application.port.out;

import java.util.List;

public interface QuestionAnswerGenerator {

    Generated generate(Request request) throws GenerationFailure;

    record Request(String generationId, long questionId, long inputRevision, String major, Long categoryId,
                   String content, String hint) {}

    record Generated(String answer, List<String> keywords) {}

    final class GenerationFailure extends Exception {
        private final boolean retryable;

        public GenerationFailure(boolean retryable) {
            this.retryable = retryable;
        }

        public boolean retryable() {
            return retryable;
        }
    }
}
