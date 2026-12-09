package com.likelion.answerfit.interview.application.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.ArrayList;
import java.util.List;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.interview.entity.SpeechVoice;
import com.likelion.answerfit.interview.entity.SpeechRate;
import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase;
import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase.Section;
import com.likelion.answerfit.interview.application.port.out.InterviewAi;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.AiFailure;
import com.likelion.answerfit.interview.application.port.out.InterviewStore;
import com.likelion.answerfit.interview.application.port.out.InterviewStore.PtStart;
import com.likelion.answerfit.interview.application.port.out.InterviewStore.SectionPlan;
import com.likelion.answerfit.interview.application.port.out.NewsSearch;
import com.likelion.answerfit.interview.entity.CompanyType;
import com.likelion.answerfit.interview.entity.InterviewType;
import com.likelion.answerfit.interview.entity.RunMode;
import com.likelion.answerfit.storage.application.port.out.BlobStoragePort;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;
import com.likelion.answerfit.user.application.port.in.UsageUseCase;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public final class InterviewProgressService implements InterviewProgressUseCase {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    // 프론트의 영상 보관 기간 상한(KEEP_MAX_DAYS)과 같다.
    private static final int KEEP_MAX_DAYS = 50;
    private static final int MAX_ANSWER_SECONDS = Short.MAX_VALUE;
    private static final int MAX_TRANSCRIPT_LENGTH = 10_000;
    // AI 서버 STT가 받는 녹음 크기 상한(AUDIO_MAX_BYTES 기본값)과 같다.
    private static final long MAX_STT_BYTES = 25L * 1024 * 1024;
    private static final int MAX_SECTIONS = 3;
    /** 가치 질문이 질문 수(3~8개)를 다 차지하지 않을 만큼 받는다. */
    private static final int MAX_CORE_VALUES = 5;
    private static final int MAX_CORE_VALUE_LENGTH = 30;
    // 프론트 면접 준비 화면(CheckStep)의 미리 듣기 문장과 같다.
    static final String SAMPLE_TEXT = "안녕하세요. 면접관 목소리가 잘 들리나요?";

    private final InterviewStore store;
    private final Supplier<InterviewAi> ai;
    private final MemberUseCase members;
    private final UsageUseCase usages;
    private final BlobStoragePort files;
    /** 목소리마다 AI 서버(Edge TTS)의 음성 이름 */
    private final Map<SpeechVoice, String> voices;
    private final Clock clock;
    private final PtArticlePicker articles;
    private final PtTaskPicker tasks;

    public InterviewProgressService(InterviewStore store, Supplier<InterviewAi> ai, MemberUseCase members,
            UsageUseCase usages, BlobStoragePort files, Map<SpeechVoice, String> voices, Clock clock,
            PtArticlePicker articles, PtTaskPicker tasks) {
        this.articles = articles;
        this.tasks = tasks;
        this.store = store;
        this.ai = ai;
        this.members = members;
        this.usages = usages;
        this.files = files;
        this.voices = Map.copyOf(voices);
        this.clock = clock;
    }

    @Override
    public long create(long memberId, Setup setup) {
        checkMember(memberId);
        validate(setup);
        requireRemaining(memberId);
        InterviewAi client = ai.get();
        if (client == null && setup.sections().stream().anyMatch(section -> section.type() != InterviewType.CS)) {
            throw new CustomException(ErrorCode.QUESTION_AI_NOT_CONFIGURED, "면접 질문 생성이 아직 설정되지 않았어요.");
        }
        try {
            // shortcut: 섹션마다 AI를 차례로 부른다. 묶은 면접 준비가 느리면 섹션을 동시에 만든다.
            List<SectionPlan> plans = new ArrayList<>();
            for (var section : setup.sections()) {
                var part = setup.only(section);
                plans.add(switch (section.type()) {
                    case CS -> new SectionPlan(section, List.of(), List.of());
                    case PERSONALITY -> new SectionPlan(section,
                            client.planPersonalityQuestions(store.personalitySource(memberId, part)), List.of());
                    case EXPERIENCE -> new SectionPlan(section, List.of(),
                            client.generateExperienceQuestions(store.experienceSource(memberId, setup.groupId(), part)));
                    case PT -> new SectionPlan(section, List.of(), List.of(), ptStart(setup.company(), client));
                });
            }
            return store.create(memberId, setup, plans);
        } catch (AiFailure failure) {
            throw new CustomException(ErrorCode.QUESTION_AI_UNAVAILABLE, failure.getMessage());
        }
    }

    /**
     * 사기업은 뉴스 기사, 공기업은 NCS 발표과제가 후보다.
     * 네이버 뉴스 키가 없거나 AI 서버에서 과제를 받지 못해 후보가 모자라면 회차를 만들지 않는다.
     */
    private PtStart ptStart(CompanyType company, InterviewAi client) {
        if (company == CompanyType.PUBLIC) {
            try {
                return PtStart.ofTasks(tasks.pick(client), clock.instant());
            } catch (PtTaskPicker.Unavailable unavailable) {
                throw new CustomException(ErrorCode.PT_TASKS_UNAVAILABLE);
            }
        }
        try {
            return PtStart.ofArticles(articles.pick(), clock.instant());
        } catch (NewsSearch.Unavailable unavailable) {
            throw new CustomException(ErrorCode.PT_ARTICLES_UNAVAILABLE);
        }
    }

    /** 계정당 면접 한도(#124). 시작하면 음성·AI 비용이 들어 화면뿐 아니라 여기서도 막는다. */
    private void requireRemaining(long memberId) {
        var usage = usages.getUsage(memberId);
        if (usage.exhausted()) {
            throw new CustomException(ErrorCode.INTERVIEW_LIMIT_REACHED,
                    "볼 수 있는 면접을 모두 봤어요(계정당 %d회). 더 보려면 관리자에게 문의해 주세요.".formatted(usage.interviewLimit()));
        }
    }

    private void validate(Setup setup) {
        var sections = setup.sections();
        if (setup.company() == null || setup.mode() == null || sections.isEmpty()
                || sections.stream().anyMatch(section -> section.type() == null)) {
            throw invalid("기업 구분, 면접 유형, 진행 방식을 골라 주세요.");
        }
        if (sections.size() > MAX_SECTIONS) throw invalid("면접 유형은 " + MAX_SECTIONS + "개까지 묶을 수 있어요.");
        if (sections.size() > 1 && setup.mode() != RunMode.REAL) throw invalid("유형 묶기는 실전 모드에서만 할 수 있어요.");
        if (sections.stream().map(Section::type).distinct().count() != sections.size()) throw invalid("같은 유형은 한 번만 고를 수 있어요.");
        // 공기업은 경험면접·PT만 공기업 기준으로 평가하고, CS·인성은 사기업 기준을 쓴다(AI 서버가 정한다).
        if (sections.stream().anyMatch(section -> section.type() == InterviewType.PT) && sections.size() > 1) {
            // 준비·발표 시간이 있어 다른 유형과 묶지 않는다.
            throw invalid("PT 면접은 다른 유형과 묶지 않고 따로 볼 수 있어요.");
        }
        if (sections.stream().anyMatch(section -> section.count() < 3 || section.count() > 8)) {
            throw invalid("질문 수는 유형마다 3~8개로 골라 주세요.");
        }
        if (sections.stream().anyMatch(section -> section.type() == InterviewType.EXPERIENCE) && setup.groupId() == null) {
            throw invalid("서류 그룹을 골라 주세요.");
        }
        if (!setup.coreValues().isEmpty() && sections.stream().noneMatch(section -> section.type() == InterviewType.PERSONALITY)) {
            throw invalid("핵심가치는 인성 면접에서만 입력할 수 있어요.");
        }
        if (setup.coreValues().size() > MAX_CORE_VALUES || setup.coreValues().stream().anyMatch(value -> value.length() > MAX_CORE_VALUE_LENGTH)) {
            throw invalid("핵심가치는 %d개까지, 각 %d자 이내로 입력해 주세요.".formatted(MAX_CORE_VALUES, MAX_CORE_VALUE_LENGTH));
        }
        LocalDate today = LocalDate.now(clock.withZone(KST));
        LocalDate keep = setup.deleteAfter();
        if (keep == null) throw invalid("영상 보관 기간을 골라 주세요.");
        if ((keep.isBefore(today) || keep.isAfter(today.plusDays(KEEP_MAX_DAYS)))) {
            throw invalid("영상 보관 날짜는 오늘부터 " + KEEP_MAX_DAYS + "일 안으로 골라 주세요.");
        }
    }

    @Override
    public InterviewView get(long memberId, long sessionId) {
        checkMember(memberId);
        return store.find(memberId, sessionId).orElse(null);
    }

    @Override
    public QuestionView answer(long memberId, long sessionId, long questionId, int seconds, String transcript,
            Integer gazeScore) {
        checkMember(memberId);
        if (seconds < 0 || seconds > MAX_ANSWER_SECONDS) throw invalid("답변 시간이 올바르지 않아요.");
        if (gazeScore != null && (gazeScore < 0 || gazeScore > 100)) throw invalid("시선 점수가 올바르지 않아요.");
        String text = transcript == null || transcript.isBlank() ? null : transcript.strip();
        if (text == null) text = transcribe(memberId, sessionId, questionId);
        if (text != null && text.length() > MAX_TRANSCRIPT_LENGTH) throw invalid("답변이 너무 길어요.");
        var record = store.recordAnswer(memberId, sessionId, questionId, (short) seconds, text,
                gazeScore == null ? null : gazeScore.shortValue());
        if (record.audioKey() != null) discardAudio(questionId, record.audioKey());
        // 발표 질문 생성이 실패하면 같은 답을 다시 보내 재시도한다(replay여도 만든다).
        var pt = store.ptQuestionSource(sessionId, questionId);
        if (pt.isPresent()) {
            preparePtQuestions(sessionId, pt.get());
            return null;
        }
        if (record.replay()) return record.existingFollowUp();
        InterviewAi client = ai.get();
        if (record.input() == null || client == null) return null;
        try {
            return store.applyTurn(sessionId, questionId, client.checkTurn(record.input())).orElse(null);
        } catch (AiFailure failure) {
            // 턴 점검이 실패해도 면접은 다음 질문으로 이어 간다. 평가는 사전 검사를 VALID로 보고 진행한다.
            return null;
        }
    }

    private void preparePtQuestions(long sessionId, InterviewAi.PtQuestionInput input) {
        InterviewAi client = ai.get();
        if (client == null) throw new CustomException(ErrorCode.QUESTION_AI_NOT_CONFIGURED, "발표 질문 생성이 아직 설정되지 않았어요.");
        try {
            store.addPtQuestions(sessionId, client.generatePtQuestions(input));
        } catch (AiFailure failure) {
            throw new CustomException(ErrorCode.QUESTION_AI_UNAVAILABLE, failure.getMessage());
        }
    }

    /** 지우지 못하면 키를 남긴다. 나가기나 영상 보관 만료가 영상과 같이 다시 지운다. */
    private void discardAudio(long questionId, String key) {
        try {
            files.delete(key);
        } catch (IOException failure) {
            // 녹음 키는 로그에 남기지 않는다(stt.md 시나리오 8).
            log.warn("글자로 바꾼 답변 음성을 지우지 못함: questionId={}, error={}", questionId,
                    failure.getClass().getSimpleName());
            return;
        }
        store.clearAudio(questionId, key);
    }

    /** 저장된 녹화를 글자로 바꾼다. 녹화가 없거나 바꿀 수 없는 녹화면 null, 무음이면 빈 문자열이다. */
    private String transcribe(long memberId, long sessionId, long questionId) {
        InterviewAi client = ai.get();
        if (client == null) return null;
        var video = store.unansweredVideo(memberId, sessionId, questionId).orElse(null);
        if (video == null) return null;
        byte[] audio;
        String mediaType;
        try {
            var blob = files.find(video.key()).orElse(null);
            // 25MB는 STT API 한도다. 따로 녹음한 음성은 업로드할 때 이 크기로 막는다.
            if (blob == null || blob.size() > MAX_STT_BYTES) return null;
            mediaType = blob.mediaType();
            try (var stream = files.open(video.key())) {
                audio = stream.readAllBytes();
            }
        } catch (IOException failure) {
            throw new CustomException(ErrorCode.SERVER_ERROR, "저장한 답변 영상을 읽지 못했어요. 다시 시도해 주세요.");
        }
        try {
            return client.transcribe(UUID.randomUUID().toString(), audio, mediaType, video.sttHints());
        } catch (AiFailure failure) {
            // 일시 오류는 답을 기록하지 않고 알려 다시 시도하게 한다. 형식이 맞지 않는 녹화는 글자 없이 진행한다.
            if (failure.retryable()) throw new CustomException(ErrorCode.QUESTION_AI_UNAVAILABLE, failure.getMessage());
            // 브라우저마다 녹화 형식이 달라(Safari는 mp4) 받지 못한 형식을 찾을 수 있게 남긴다. 답변 내용은 남기지 않는다.
            log.warn("답변 녹화를 글자로 바꾸지 못함: question={}, mediaType={}", questionId, mediaType);
            return null;
        }
    }

    @Override
    public byte[] speech(long memberId, long sessionId, long questionId) {
        checkMember(memberId);
        var question = store.questionText(memberId, sessionId, questionId);
        return synthesize(question.text(), question.shared(), question.voice(), question.rate());
    }

    @Override
    public byte[] sampleSpeech(long memberId, SpeechVoice voice, SpeechRate rate) {
        checkMember(memberId);
        return synthesize(SAMPLE_TEXT, true, voice, rate);
    }

    /** 실패하면 프론트가 브라우저 음성으로 대신 읽는다. shared인 문장만 음성을 저장해 다시 쓴다. */
    private byte[] synthesize(String text, boolean shared, SpeechVoice choice, SpeechRate rate) {
        String voice = voices.get(choice);
        String key = speechKey(voice, rate, text);
        if (shared) {
            var saved = store.speech(key);
            if (saved.isPresent()) return saved.get();
        }
        InterviewAi client = ai.get();
        if (client == null) {
            throw new CustomException(ErrorCode.QUESTION_AI_NOT_CONFIGURED, "질문 음성이 아직 설정되지 않았어요.");
        }
        try {
            byte[] audio = client.synthesize(UUID.randomUUID().toString(), text, voice, rate);
            if (shared) store.saveSpeech(key, voice, audio);
            return audio;
        } catch (AiFailure failure) {
            throw new CustomException(ErrorCode.QUESTION_AI_UNAVAILABLE, failure.getMessage());
        }
    }

    /** 보통 속도는 속도를 고르기 전에 저장한 음성과 키가 같다. */
    static String speechKey(String voice, SpeechRate rate, String text) {
        String source = rate == SpeechRate.NORMAL ? voice + "\n" + text : voice + "\n" + rate + "\n" + text;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(source.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    @Override
    public void finish(long memberId, long sessionId) {
        checkMember(memberId);
        store.finish(memberId, sessionId);
    }

    private void checkMember(long memberId) {
        if (members.getMe(memberId).isSuspended()) throw new CustomException(ErrorCode.SUSPENDED);
    }

    private static CustomException invalid(String message) {
        return new CustomException(ErrorCode.INVALID_INPUT, message);
    }
}
