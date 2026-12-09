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
    /** gazeScore는 0~100이거나 null(측정 없음)이다 */
    QuestionView answer(long memberId, long sessionId, long questionId, int seconds, String transcript,
            Integer gazeScore);

    void finish(long memberId, long sessionId);

    /** 질문을 읽은 MP3. 같은 문장은 저장해 둔 음성을 쓴다. */
    byte[] speech(long memberId, long sessionId, long questionId);

    /** 면접 준비 화면에서 목소리를 미리 듣는 문장 */
    byte[] sampleSpeech(long memberId, SpeechVoice voice, SpeechRate rate);

    /**
     * sections는 진행 순서대로다. 실전 모드에서만 유형을 3개까지 묶는다(#144).
     * groupId는 경험·인성 면접에만 쓴다. deleteAfter가 지나면 영상을 지운다. voice·rate는 질문을 읽는 목소리와 속도다.
     * coreValues는 인성 면접에서 직접 입력한 회사 핵심가치다. 앞뒤 공백과 빈 값·중복을 뺀다.
     */
    record Setup(CompanyType company, RunMode mode, List<Section> sections, Long groupId, LocalDate deleteAfter,
                 SpeechVoice voice, SpeechRate rate, List<String> coreValues) {
        public Setup {
            sections = sections == null ? List.of() : List.copyOf(sections);
            coreValues = coreValues == null ? List.of() : coreValues.stream().filter(Objects::nonNull)
                    .map(String::strip).filter(value -> !value.isEmpty()).distinct().toList();
        }

        /** 첫 섹션의 유형. 섹션 하나만 다루는 곳에서 쓴다. */
        public InterviewType type() {
            return sections.isEmpty() ? null : sections.getFirst().type();
        }

        public int count() {
            return sections.isEmpty() ? 0 : sections.getFirst().count();
        }

        /** 섹션 하나만 담은 설정. 섹션마다 질문을 만들 때 쓴다. */
        public Setup only(Section section) {
            return new Setup(company, mode, List.of(section), groupId, deleteAfter, voice, rate,
                    section.type() == InterviewType.PERSONALITY ? coreValues : List.of());
        }
    }

    record Section(InterviewType type, int count) {}

    /** type은 이 질문이 속한 섹션의 유형이다. */
    record QuestionView(long id, InterviewType type, String category, String text, String hint) {}

    /** type은 첫 섹션의 유형이다. */
    record InterviewView(long id, RunMode mode, InterviewType type, List<Section> sections, List<QuestionView> questions) {}
}
