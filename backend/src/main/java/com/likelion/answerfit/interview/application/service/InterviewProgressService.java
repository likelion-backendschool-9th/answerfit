package com.likelion.answerfit.interview.application.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import java.util.function.Supplier;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase;
import com.likelion.answerfit.interview.application.port.out.InterviewAi;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.AiFailure;
import com.likelion.answerfit.interview.application.port.out.InterviewStore;
import com.likelion.answerfit.interview.entity.CompanyType;
import com.likelion.answerfit.interview.entity.InterviewType;
import com.likelion.answerfit.storage.application.port.out.BlobStoragePort;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public final class InterviewProgressService implements InterviewProgressUseCase {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    // 프론트의 영상 보관 기간 상한(KEEP_MAX_DAYS)과 같다.
    private static final int KEEP_MAX_DAYS = 50;
    private static final int MAX_ANSWER_SECONDS = Short.MAX_VALUE;
    private static final int MAX_TRANSCRIPT_LENGTH = 10_000;
    // 여성 목소리. 남성(기본)은 설정 answerfit.interview.tts-voice다. AI 서버 AZURE_TTS_VOICES에 둘 다 있어야 한다.
    private static final String FEMALE_VOICE = "ko-KR-SunHiNeural";
    private static final java.util.Set<String> VOICES = java.util.Set.of("male", "female");
    /** 말하는 속도를 Azure prosody rate 백분율로 바꾼다 */
    private static final java.util.Map<String, Integer> RATES = java.util.Map.of("slow", -15, "normal", 0, "fast", 15);
    private static final java.time.Duration SPEECH_KEEP = java.time.Duration.ofDays(30);
    // AI 서버 STT가 받는 녹음 크기 상한(AUDIO_MAX_BYTES 기본값)과 같다.
    private static final long MAX_STT_BYTES = 25L * 1024 * 1024;
    // 프론트 면접 준비 화면(CheckStep)의 미리 듣기 문장과 같다.
    static final String SAMPLE_TEXT = "안녕하세요. 면접관 목소리가 잘 들리나요?";

    private final InterviewStore store;
    private final Supplier<InterviewAi> ai;
    private final MemberUseCase members;
    private final BlobStoragePort files;
    private final String voice;
    private final Clock clock;

    public InterviewProgressService(InterviewStore store, Supplier<InterviewAi> ai, MemberUseCase members,
            BlobStoragePort files, String voice, Clock clock) {
        this.store = store;
        this.ai = ai;
        this.members = members;
        this.files = files;
        this.voice = voice;
        this.clock = clock;
    }

    @Override
    public long create(long memberId, Setup setup) {
        checkMember(memberId);
        validate(setup);
        if (setup.type() == InterviewType.CS) return store.createCs(memberId, setup);
        InterviewAi client = ai.get();
        if (client == null) {
            throw new CustomException(ErrorCode.QUESTION_AI_NOT_CONFIGURED, "면접 질문 생성이 아직 설정되지 않았어요.");
        }
        try {
            if (setup.type() == InterviewType.PERSONALITY) {
                var source = store.personalitySource(memberId, setup);
                return store.createPersonality(memberId, setup, client.planPersonalityQuestions(source));
            }
            var source = store.experienceSource(memberId, setup.groupId(), setup);
            return store.createExperience(memberId, setup, client.generateExperienceQuestions(source));
        } catch (AiFailure failure) {
            throw new CustomException(ErrorCode.QUESTION_AI_UNAVAILABLE, failure.getMessage());
        }
    }

    private void validate(Setup setup) {
        if (setup.company() == null || setup.mode() == null || setup.type() == null) {
            throw invalid("기업 구분, 면접 유형, 진행 방식을 골라 주세요.");
        }
        // 지금 평가 기준은 사기업만 있다(AI 서버 TRACK_NOT_SUPPORTED).
        if (setup.company() != CompanyType.PRIVATE) throw invalid("공기업 면접은 아직 준비 중이에요.");
        if (setup.type() == InterviewType.PT) throw invalid("PT 면접은 아직 준비 중이에요.");
        if (setup.count() < 3 || setup.count() > 8) throw invalid("질문 수는 3~8개로 골라 주세요.");
        if (setup.type() == InterviewType.EXPERIENCE && setup.groupId() == null) throw invalid("서류 그룹을 골라 주세요.");
        LocalDate today = LocalDate.now(clock.withZone(KST));
        LocalDate keep = setup.deleteAfter();
        if (keep != null && (keep.isBefore(today) || keep.isAfter(today.plusDays(KEEP_MAX_DAYS)))) {
            throw invalid("영상 보관 날짜는 오늘부터 " + KEEP_MAX_DAYS + "일 안으로 골라 주세요.");
        }
        if (!VOICES.contains(setup.voice()) || !RATES.containsKey(setup.speed())) {
            throw invalid("면접관 목소리와 말하는 속도를 골라 주세요.");
        }
    }

    @Override
    public InterviewView get(long memberId, long sessionId) {
        checkMember(memberId);
        return store.find(memberId, sessionId).orElse(null);
    }

    @Override
    public QuestionView answer(long memberId, long sessionId, long questionId, int seconds, String transcript) {
        checkMember(memberId);
        if (seconds < 0 || seconds > MAX_ANSWER_SECONDS) throw invalid("답변 시간이 올바르지 않아요.");
        String text = transcript == null || transcript.isBlank() ? null : transcript.strip();
        if (text == null) text = transcribe(memberId, sessionId, questionId);
        if (text != null && text.length() > MAX_TRANSCRIPT_LENGTH) throw invalid("답변이 너무 길어요.");
        var record = store.recordAnswer(memberId, sessionId, questionId, (short) seconds, text);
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

    /** 저장된 녹화를 글자로 바꾼다. 녹화가 없거나 바꿀 수 없는 녹화면 null, 무음이면 빈 문자열이다. */
    private String transcribe(long memberId, long sessionId, long questionId) {
        InterviewAi client = ai.get();
        if (client == null) return null;
        var key = store.unansweredVideoKey(memberId, sessionId, questionId);
        if (key.isEmpty()) return null;
        byte[] audio;
        String mediaType;
        try {
            var blob = files.find(key.get()).orElse(null);
            // shortcut: 25MB가 넘는 긴 녹화는 글자로 바꾸지 않는다. 음성만 따로 녹음하면 없앨 수 있다.
            if (blob == null || blob.size() > MAX_STT_BYTES) return null;
            mediaType = blob.mediaType();
            try (var stream = files.open(key.get())) {
                audio = stream.readAllBytes();
            }
        } catch (IOException failure) {
            throw new CustomException(ErrorCode.SERVER_ERROR, "저장한 답변 영상을 읽지 못했어요. 다시 시도해 주세요.");
        }
        try {
            return client.transcribe(UUID.randomUUID().toString(), audio, mediaType);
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
        return synthesize(question.text(), question.shared(), question.voice(), question.speed());
    }

    @Override
    public byte[] sampleSpeech(long memberId, String voiceKey, String speed) {
        checkMember(memberId);
        if (!VOICES.contains(voiceKey) || !RATES.containsKey(speed)) throw invalid("목소리와 속도를 다시 골라 주세요.");
        return synthesize(SAMPLE_TEXT, true, voiceKey, speed);
    }

    @Override
    public int cleanSpeeches() {
        // 문제은행 문장은 거의 바뀌지 않아 한 달마다 새로 만들어도 비용이 작다.
        return store.deleteSpeechesBefore(clock.instant().minus(SPEECH_KEEP));
    }

    /**
     * 실패하면 프론트가 브라우저 음성으로 대신 읽는다. shared인 문장만 음성을 저장해 다시 쓴다.
     * voiceKey·speed가 없으면(예전 회차) 남성·보통이다.
     */
    private byte[] synthesize(String text, boolean shared, String voiceKey, String speed) {
        String name = "female".equals(voiceKey) ? FEMALE_VOICE : voice;
        int rate = RATES.getOrDefault(speed == null ? "normal" : speed, 0);
        // 보통 속도는 예전 키를 그대로 써 저장해 둔 음성을 다시 쓴다.
        String key = speechKey(rate == 0 ? name : name + "@" + rate, text);
        if (shared) {
            var saved = store.speech(key);
            if (saved.isPresent()) return saved.get();
        }
        InterviewAi client = ai.get();
        if (client == null) {
            throw new CustomException(ErrorCode.QUESTION_AI_NOT_CONFIGURED, "질문 음성이 아직 설정되지 않았어요.");
        }
        try {
            byte[] audio = client.synthesize(UUID.randomUUID().toString(), text, name, rate);
            if (shared) store.saveSpeech(key, name, audio);
            return audio;
        } catch (AiFailure failure) {
            throw new CustomException(ErrorCode.QUESTION_AI_UNAVAILABLE, failure.getMessage());
        }
    }

    static String speechKey(String voice, String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest((voice + "\n" + text).getBytes(StandardCharsets.UTF_8));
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
