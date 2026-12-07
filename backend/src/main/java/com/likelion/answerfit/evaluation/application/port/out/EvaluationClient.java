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
    /** turns의 마지막 턴을 CS 턴 판정으로 다시 판정한다. 앞의 턴은 같은 스레드의 이전 턴이다. */
    CsJudgment judgeCsTurn(String requestId, CompanyType companyType, Bank bank, List<Turn> turns) throws EvaluationFailure;

    /** judgment는 사전 검사에 걸리면 null이다. similarity는 턴 점검이 저장하는 값과 같은 숫자다. */
    record CsJudgment(String precheck, JsonNode judgment, JsonNode similarity) {}

    /** meta는 interview_questions.rubric_meta다. 없으면 빈 객체다. */
    record Turn(long questionId, boolean main, String text, String answerText, String precheck, JsonNode meta) {}

    /** CS 메인 질문의 문제은행 값 */
    record Bank(String category, String modelAnswer, List<String> keywords) {}

    /** experiences는 경험 적합도에 쓰는 회원의 최근 등록 경험이다. 사기업 경험 면접이 아니면 비어 있다. pt는 PT만 있다. */
    record ThreadInput(String requestId, InterviewType type, CompanyType companyType, long mainQuestionId,
                       String intent, List<Turn> turns, Bank bank, boolean hasJobDescription, List<String> coreValues,
                       List<RegisteredExperience> experiences, PtContext pt) {}

    /** 고른 기사와 준비 메모. 메모가 없으면 빈 문자열이다. */
    /** 공기업은 taskId(NCS 발표과제)가 있고, 사기업은 null이다. presentationSeconds는 발표에 실제로 쓴 시간이다. */
    record PtContext(String title, String summary, String press, String memo, String taskId, int presentationSeconds) {}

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
