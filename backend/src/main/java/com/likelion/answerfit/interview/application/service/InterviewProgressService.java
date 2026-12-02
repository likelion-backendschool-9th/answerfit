package com.likelion.answerfit.interview.application.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.function.Supplier;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase;
import com.likelion.answerfit.interview.application.port.out.InterviewAi;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.AiFailure;
import com.likelion.answerfit.interview.application.port.out.InterviewStore;
import com.likelion.answerfit.interview.entity.CompanyType;
import com.likelion.answerfit.interview.entity.InterviewType;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;
import com.likelion.answerfit.user.application.port.in.UsageUseCase;

public final class InterviewProgressService implements InterviewProgressUseCase {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    // 프론트의 영상 보관 기간 상한(KEEP_MAX_DAYS)과 같다.
    private static final int KEEP_MAX_DAYS = 50;
    private static final int MAX_ANSWER_SECONDS = Short.MAX_VALUE;
    private static final int MAX_TRANSCRIPT_LENGTH = 10_000;

    private final InterviewStore store;
    private final Supplier<InterviewAi> ai;
    private final MemberUseCase members;
    private final UsageUseCase usages;
    private final Clock clock;

    public InterviewProgressService(InterviewStore store, Supplier<InterviewAi> ai, MemberUseCase members,
            UsageUseCase usages, Clock clock) {
        this.store = store;
        this.ai = ai;
        this.members = members;
        this.usages = usages;
        this.clock = clock;
    }

    @Override
    public long create(long memberId, Setup setup) {
        checkMember(memberId);
        validate(setup);
        requireRemaining(memberId);
        if (setup.type() == InterviewType.CS) return store.createCs(memberId, setup);
        InterviewAi client = ai.get();
        if (client == null) {
            throw new CustomException(ErrorCode.QUESTION_AI_NOT_CONFIGURED, "면접 질문 생성이 아직 설정되지 않았어요.");
        }
        var source = store.experienceSource(memberId, setup.groupId(), setup);
        try {
            var questions = client.generateExperienceQuestions(source);
            // 질문을 만드는 동안(최대 60초) 다른 곳에서 시작한 면접도 센다.
            requireRemaining(memberId);
            return store.createExperience(memberId, setup, questions);
        } catch (AiFailure failure) {
            throw new CustomException(ErrorCode.QUESTION_AI_UNAVAILABLE, failure.getMessage());
        }
    }

    /** 하루 이용 한도(#72). 시작하면 음성·AI 비용이 들어 화면뿐 아니라 여기서도 막는다. */
    private void requireRemaining(long memberId) {
        var usage = usages.getUsage(memberId);
        if (usage.remainingToday() <= 0) {
            throw new CustomException(ErrorCode.INTERVIEW_DAILY_LIMIT_REACHED,
                    "오늘 볼 수 있는 면접을 모두 봤어요(하루 %d회). 내일 다시 시작해 주세요.".formatted(usage.dailyLimit()));
        }
    }

    private void validate(Setup setup) {
        if (setup.company() == null || setup.mode() == null || setup.type() == null) {
            throw invalid("기업 구분, 면접 유형, 진행 방식을 골라 주세요.");
        }
        // 지금 평가 기준은 사기업만 있다(AI 서버 TRACK_NOT_SUPPORTED).
        if (setup.company() != CompanyType.PRIVATE) throw invalid("공기업 면접은 아직 준비 중이에요.");
        // shortcut: 인성 면접은 문제은행 질문의 능력단위 저장 방식을 정한 뒤 연다(#88).
        if (setup.type() != InterviewType.CS && setup.type() != InterviewType.EXPERIENCE) {
            throw invalid("인성 · 컬쳐핏, PT 면접은 아직 준비 중이에요.");
        }
        if (setup.count() < 3 || setup.count() > 8) throw invalid("질문 수는 3~8개로 골라 주세요.");
        if (setup.type() == InterviewType.EXPERIENCE && setup.groupId() == null) throw invalid("서류 그룹을 골라 주세요.");
        LocalDate today = LocalDate.now(clock.withZone(KST));
        LocalDate keep = setup.deleteAfter();
        if (keep != null && (keep.isBefore(today) || keep.isAfter(today.plusDays(KEEP_MAX_DAYS)))) {
            throw invalid("영상 보관 날짜는 오늘부터 " + KEEP_MAX_DAYS + "일 안으로 골라 주세요.");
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
