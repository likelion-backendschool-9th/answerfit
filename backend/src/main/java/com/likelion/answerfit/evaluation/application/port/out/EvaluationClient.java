package com.likelion.answerfit.evaluation.application.port.out;

import java.util.List;

import com.likelion.answerfit.interview.entity.CompanyType;
import com.likelion.answerfit.interview.entity.InterviewType;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.RegisteredExperience;

import tools.jackson.databind.JsonNode;

/** AI 서버의 스레드 판정과 섹션 점수 API */
public interface EvaluationClient {

    JsonNode evaluateThread(ThreadInput input) throws EvaluationFailure;

    JsonNode scoreSection(SectionInput input) throws EvaluationFailure;

    /** 경험 적합도(#140). input.experiences()가 비어 있지 않을 때만 부른다. */
    JsonNode judgeExperienceFit(ThreadInput input) throws EvaluationFailure;

    /** meta는 interview_questions.rubric_meta다. 없으면 빈 객체다. */
    record Turn(long questionId, boolean main, String text, String answerText, String precheck, JsonNode meta) {}

    /** CS 메인 질문의 문제은행 값 */
    record Bank(String category, String modelAnswer, List<String> keywords) {}

    /** experiences는 경험 적합도에 쓰는 회원의 최근 등록 경험이다. 사기업 경험 면접이 아니면 비어 있다. */
    record ThreadInput(String requestId, InterviewType type, CompanyType companyType, long mainQuestionId,
                       String intent, List<Turn> turns, Bank bank, boolean hasJobDescription, List<String> coreValues,
                       List<RegisteredExperience> experiences) {}

    /** threads는 저장한 스레드 판정 응답들이다. */
    record SectionInput(String requestId, InterviewType type, CompanyType companyType, String rubricVersion,
                        List<JsonNode> threads) {}

    final class EvaluationFailure extends Exception {
        private final boolean retryable;

        public EvaluationFailure(boolean retryable, String message) {
            super(message);
            this.retryable = retryable;
        }

        public boolean retryable() {
            return retryable;
        }
    }
}
