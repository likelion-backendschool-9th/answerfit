package com.likelion.answerfit.interview.application.port.out;

import java.util.List;

import com.likelion.answerfit.interview.entity.SpeechRate;
import com.likelion.answerfit.interview.entity.CompanyType;
import com.likelion.answerfit.interview.entity.InterviewType;

import tools.jackson.databind.JsonNode;

/** AI 서버의 질문 생성과 턴 점검 API. 요청 형식은 ai-server/docs/api-examples를 따른다. */
public interface InterviewAi {

    List<GeneratedQuestion> generateExperienceQuestions(QuestionSetInput input) throws AiFailure;

    List<PlannedQuestion> planPersonalityQuestions(PersonalitySetInput input) throws AiFailure;

    TurnOutcome checkTurn(TurnInput input) throws AiFailure;

    /**
     * PT 발표를 바탕으로 질의응답 질문을 만든다. 질문 meta에 겨냥한 능력단위(rubricMeta.targetUnitIds)가 있다.
     * 공기업은 확인하려는 평가준거를 probeId로 두어, 최종 판정 때 그 준거와 답변을 짝짓는다.
     */
    PtQuestions generatePtQuestions(PtQuestionInput input) throws AiFailure;

    /** 공기업 PT 발표과제 목록(NCS). 회차를 만들 때 이 중 후보를 고른다. */
    List<PtTask> publicPtTasks(String requestId) throws AiFailure;

    /** 모범답안을 임베딩한다. CS 답변 유사도에 다시 쓴다. */
    Embeddings embedModelAnswers(String requestId, List<String> texts) throws AiFailure;

    /** 무음이면 빈 문자열이다. */
    /** phraseHints는 인식을 돕는 용어(AI 서버가 Groq Whisper prompt로 넣는다)다. */
    String transcribe(String requestId, byte[] audio, String mediaType, List<String> phraseHints) throws AiFailure;

    /** 문장을 읽은 MP3 */
    byte[] synthesize(String requestId, String text, String voice, SpeechRate rate) throws AiFailure;

    record SourceDocument(long documentId, String docType, String text) {}

    /**
     * presentation은 발표를 글자로 바꾼 것이고, 바꾸지 못했으면 빈 문자열이다. memo는 없으면 빈 문자열이다.
     * 공기업은 taskId(NCS 발표과제)가 있고, article에는 과제 제목·지시문·직무가 들어 있다. 사기업은 taskId가 null이다.
     */
    record PtQuestionInput(String requestId, CompanyType companyType, String taskId, String articleTitle,
                           String articleSummary, String articlePress, String presentation, String memo,
                           int presentationSeconds, int questionCount) {}

    /** 공기업 PT 발표과제. artifact는 메모에 꼭 적어야 하는 산출물(none·code·diagram)이다. */
    record PtTask(String taskId, String track, String title, String instruction, String background, String artifact) {}

    /** presentationMeta는 발표 문항에 저장할 {"rubricMeta": ...}다. 발표와 질의응답을 한 스레드로 판정할 때 쓴다. */
    record PtQuestions(List<GeneratedQuestion> questions, JsonNode presentationMeta) {}

    record Competency(long competencyId, String name, String description, String evidence) {}

    /** 경험 정리에 등록한 경험. activityType·organization·role은 없을 수 있다. */
    record RegisteredExperience(long experienceId, String title, String activityType, String organization, String role,
                                List<ExperienceDetail> details) {}

    record ExperienceDetail(List<String> keywords, String content, String performance) {}

    record QuestionSetInput(String requestId, CompanyType companyType, int questionCount,
                            List<SourceDocument> documents, List<Competency> competencies,
                            List<RegisteredExperience> experiences) {}

    /** meta는 interview_questions.rubric_meta에 그대로 저장한다. */
    record GeneratedQuestion(String text, String intent, String hint, Long competencyId, JsonNode meta) {}

    record BankCandidate(long bankQuestionId, String unitId, String text, String hint) {}

    /** 서류 그룹의 직무기술서에서 뽑은 회사 핵심가치. id는 document_competencies의 ID다(#132). */
    record CoreValue(Long id, String name) {}

    /**
     * excludedBankQuestionIds는 이 회원이 전에 받은 질문이다. 다른 질문이 모자랄 때만 다시 나온다.
     * coreValues가 있으면 AI가 가치 질문을 섞는다.
     */
    record PersonalitySetInput(String requestId, CompanyType companyType, int questionCount, List<BankCandidate> candidates,
                               List<Long> excludedBankQuestionIds, List<CoreValue> coreValues) {}

    /** bankQuestionId가 null이면 핵심가치 질문이다. meta는 interview_questions.rubric_meta에 그대로 저장한다. */
    record PlannedQuestion(Long bankQuestionId, String text, String hint, String intent, JsonNode meta) {}

    record Turn(long questionId, boolean main, String text, String answerText) {}

    /** CS 메인 질문의 문제은행 값 */
    /** embedding은 저장해 둔 모범답안 임베딩이다. 없거나 모범답안이 바뀌었으면 null이다. */
    record Bank(String category, String modelAnswer, List<String> keywords, Embedding embedding) {}

    record Embedding(String model, float[] vector) {}

    /** vectors는 보낸 문장과 순서가 같다. */
    record Embeddings(String model, List<float[]> vectors) {}

    /** mainMeta는 메인 질문의 rubric_meta, followUpMetas는 이미 낸 꼬리질문들의 rubric_meta다. */
    record TurnInput(String requestId, InterviewType type, CompanyType companyType, Turn main, JsonNode mainMeta,
                     Bank bank, Turn current, List<Turn> previous, List<JsonNode> followUpMetas) {}

    /** currentMeta는 지금 답한 질문의 rubric_meta에 더할 값이다. */
    record TurnOutcome(String precheck, JsonNode currentMeta, FollowUp followUp) {}

    record FollowUp(String text, String intent, JsonNode meta) {}

    final class AiFailure extends Exception {
        private final boolean retryable;

        public AiFailure(String message) {
            this(message, false);
        }

        public AiFailure(String message, boolean retryable) {
            super(message);
            this.retryable = retryable;
        }

        /** 같은 요청을 다시 보내면 성공할 수 있는 오류(연결, 시간 초과, 5xx) */
        public boolean retryable() {
            return retryable;
        }
    }
}
