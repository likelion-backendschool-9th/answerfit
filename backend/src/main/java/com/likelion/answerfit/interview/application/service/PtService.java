package com.likelion.answerfit.interview.application.service;

import java.time.Clock;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.interview.application.port.in.PtUseCase;
import com.likelion.answerfit.interview.application.port.out.PtStore;
import com.likelion.answerfit.interview.entity.InterviewPt;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;

public final class PtService implements PtUseCase {

    private final PtStore store;
    private final MemberUseCase members;
    private final Clock clock;

    public PtService(PtStore store, MemberUseCase members, Clock clock) {
        this.store = store;
        this.members = members;
        this.clock = clock;
    }

    @Override
    public PtView get(long memberId, long sessionId) {
        checkMember(memberId);
        return store.find(memberId, sessionId, clock.instant()).orElse(null);
    }

    @Override
    public void select(long memberId, long sessionId, long articleId) {
        checkMember(memberId);
        store.select(memberId, sessionId, articleId, clock.instant());
    }

    @Override
    public void writeMemo(long memberId, long sessionId, String memo) {
        checkMember(memberId);
        if (memo != null && memo.length() > InterviewPt.MAX_MEMO_LENGTH) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "메모는 %,d자까지 쓸 수 있어요.".formatted(InterviewPt.MAX_MEMO_LENGTH));
        }
        store.writeMemo(memberId, sessionId, memo);
    }

    @Override
    public PtView startPresentation(long memberId, long sessionId) {
        checkMember(memberId);
        return store.startPresentation(memberId, sessionId, clock.instant());
    }

    private void checkMember(long memberId) {
        if (members.getMe(memberId).isSuspended()) throw new CustomException(ErrorCode.SUSPENDED);
    }
}
