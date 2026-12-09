package com.likelion.answerfit.interview.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.likelion.answerfit.interview.entity.SpeechVoice;
import com.likelion.answerfit.interview.entity.SpeechRate;
import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase.InterviewView;
import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase.QuestionView;
import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase.Section;
import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase.Setup;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.GeneratedQuestion;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.PersonalitySetInput;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.PlannedQuestion;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.QuestionSetInput;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.TurnInput;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.TurnOutcome;

/** 외부 호출 중에는 트랜잭션을 열지 않는다. 메서드마다 짧은 트랜잭션이다. */
public interface InterviewStore {


    /** 본인 서류 그룹의 분석된 서류와 직무역량 */
    QuestionSetInput experienceSource(long memberId, long groupId, Setup setup);

    /** 능력단위가 지정된 승인 인성 질문과 이 회원이 전에 받은 인성 질문 */
    PersonalitySetInput personalitySource(long memberId, Setup setup);

    /**
     * 회차와 섹션을 순서대로 만든다. 한도는 섹션 수와 관계없이 1회로 센다.
     * CS 섹션은 문제은행에서 승인된 질문을 무작위로 고른다.
     */
    long create(long memberId, Setup setup, List<SectionPlan> sections);

    /**
     * 섹션 하나의 질문. 인성은 planned, 경험은 generated만 쓰고 CS·PT는 둘 다 비어 있다.
     * PT는 질문 대신 과제 후보(사기업은 기사, 공기업은 NCS 발표과제)와 후보를 보여 준 시각(pt)을 저장한다.
     * 다른 유형은 pt가 null이다.
     */
    record SectionPlan(Section section, List<PlannedQuestion> planned, List<GeneratedQuestion> generated, PtStart pt) {
        public SectionPlan(Section section, List<PlannedQuestion> planned, List<GeneratedQuestion> generated) {
            this(section, planned, generated, null);
        }
    }

    /** 사기업은 articles, 공기업은 tasks만 채운다. */
    record PtStart(List<NewsSearch.NewsItem> articles, List<InterviewAi.PtTask> tasks, Instant shownAt) {

        public static PtStart ofArticles(List<NewsSearch.NewsItem> articles, Instant shownAt) {
            return new PtStart(articles, List.of(), shownAt);
        }

        public static PtStart ofTasks(List<InterviewAi.PtTask> tasks, Instant shownAt) {
            return new PtStart(List.of(), tasks, shownAt);
        }
    }

    /** 진행 중인 본인 면접만 */
    Optional<InterviewView> find(long memberId, long sessionId);

    /**
     * 진행 중인 본인 면접의 질문 문장. shared는 문제은행 문장이라 다른 회원과 음성을 나눠 써도 되는지다.
     * 생성·꼬리질문은 회원 답변·서류에서 나온 문장이라 음성을 저장하지 않는다.
     */
    QuestionText questionText(long memberId, long sessionId, long questionId);

    record QuestionText(String text, boolean shared, SpeechVoice voice, SpeechRate rate) {}

    Optional<byte[]> speech(String speechKey);

    /** 다른 요청이 같은 음성을 먼저 저장했으면 그대로 둔다. */
    void saveSpeech(String speechKey, String voice, byte[] audio);

    /** 임베딩이 없거나 임베딩한 뒤 모범답안이 바뀐 승인 CS 질문. 최대 limit개 */
    List<ModelAnswer> staleModelAnswers(int limit);

    /** embeddings.vectors()는 answers와 순서가 같다. */
    void saveModelAnswerEmbeddings(List<ModelAnswer> answers, InterviewAi.Embeddings embeddings);

    record ModelAnswer(long questionId, String text) {}

    /** cutoff 전에 만든 질문 음성을 지우고 지운 개수를 돌려준다. */
    int deleteSpeechesBefore(Instant cutoff);

    /** 아직 답하지 않은 본인 문항에 저장된 녹화. 따로 녹음한 음성이 있으면 그 키다. 답했거나 녹화가 없으면 비어 있다. */
    Optional<UnansweredVideo> unansweredVideo(long memberId, long sessionId, long questionId);

    /** sttHints는 CS 질문(꼬리질문은 메인 질문)의 문제은행 키워드다. 다른 유형이면 비어 있다. */
    record UnansweredVideo(String key, List<String> sttHints) {}

    /** 답을 기록한다. 이미 답한 질문이면 replay가 true다. */
    AnswerRecord recordAnswer(long memberId, long sessionId, long questionId, short seconds, String transcript,
            Short gazeScore);

    /** 답한 PT 발표이고 아직 질의응답 질문이 없으면 질문 생성에 보낼 기사·발표·메모다. 그 밖에는 비어 있다. */
    Optional<InterviewAi.PtQuestionInput> ptQuestionSource(long sessionId, long questionId);

    /** 질의응답 질문을 발표의 꼬리질문으로 저장하고 질의응답을 연다. 이미 열었거나 면접이 끝났으면 그대로 둔다. */
    void addPtQuestions(long sessionId, InterviewAi.PtQuestions questions);

    /** 턴 결과를 저장하고, 메인 질문이면 꼬리질문을 만든다. 면접이 끝났으면 저장하지 않는다. */
    Optional<QuestionView> applyTurn(long sessionId, long questionId, TurnOutcome outcome);

    /** 묻지 않은 꼬리질문을 지우고 분석을 시작한다. 이미 분석 중이면 그대로 둔다. */
    void finish(long memberId, long sessionId);

    /** 음성 파일을 지운 뒤 문항의 음성 키를 지운다. 키가 그사이 바뀌었으면 그대로 둔다. */
    void clearAudio(long questionId, String audioKey);

    /** input이 null이면 AI를 부르지 않는다(답변 텍스트 없음, 재전송). */
    /** audioKey는 다 쓴 글자 변환용 음성이다. 호출한 쪽이 파일을 지운 뒤 clearAudio를 부른다. */
    record AnswerRecord(boolean replay, QuestionView existingFollowUp, TurnInput input, String audioKey) {}
}
