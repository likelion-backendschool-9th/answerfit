package com.likelion.answerfit.interview.application.port.in;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import com.likelion.answerfit.interview.entity.CompanyType;
import com.likelion.answerfit.interview.entity.InterviewType;
import com.likelion.answerfit.interview.entity.RunMode;
import com.likelion.answerfit.interview.entity.SpeechRate;
import com.likelion.answerfit.interview.entity.SpeechVoice;

public interface InterviewProgressUseCase {

    long create(long memberId, Setup setup);

    /** 진행 중인 본인 면접이 아니면 null */
    InterviewView get(long memberId, long sessionId);

    /** 꼬리질문이 있으면 돌려준다. transcript가 비면 꼬리질문을 만들지 않는다. */
    QuestionView answer(long memberId, long sessionId, long questionId, int seconds, String transcript);

    void finish(long memberId, long sessionId);

    /** 질문을 읽은 MP3. 같은 문장은 저장해 둔 음성을 쓴다. */
    byte[] speech(long memberId, long sessionId, long questionId);

    /** 면접 준비 화면에서 목소리를 미리 듣는 문장 */
    byte[] sampleSpeech(long memberId, SpeechVoice voice, SpeechRate rate);

    /** groupId는 경험 면접에만 쓴다. deleteAfter가 지나면 영상을 지운다. */
    /** coreValues는 인성 면접에서 직접 입력한 회사 핵심가치다. 앞뒤 공백과 빈 값·중복을 뺀다. */
    record Setup(CompanyType company, RunMode mode, InterviewType type, int count, Long groupId, LocalDate deleteAfter,
                 SpeechVoice voice, SpeechRate rate, List<String> coreValues) {
        public Setup {
            coreValues = coreValues == null ? List.of() : coreValues.stream().filter(Objects::nonNull)
                    .map(String::strip).filter(value -> !value.isEmpty()).distinct().toList();
        }
    }

    record QuestionView(long id, String category, String text, String hint) {}

    record InterviewView(long id, RunMode mode, InterviewType type, List<QuestionView> questions) {}
}
