package com.likelion.answerfit.interview.application.service;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.interview.application.port.in.InterviewResultUseCase;
import com.likelion.answerfit.interview.application.port.out.InterviewResultPort;
import com.likelion.answerfit.interview.domain.model.InterviewResultView;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class InterviewResultService implements InterviewResultUseCase {
    private final InterviewResultPort results;
    private final MemberUseCase members;

    private void check(long memberId) {
        if (members.getMe(memberId).isSuspended()) throw new CustomException(ErrorCode.SUSPENDED);
    }

    @Transactional(readOnly = true)
    public InterviewResultView get(long memberId, long sessionId) {
        check(memberId);
        return results.get(memberId, sessionId).orElse(null);
    }

    @Transactional(readOnly = true)
    public InterviewResultView.Progress progress(long memberId, long sessionId) {
        check(memberId);
        return results.progress(memberId, sessionId).orElse(null);
    }

    public void rename(long memberId, long sessionId, String title) {
        check(memberId);
        String clean = title == null ? "" : title.trim();
        if (clean.isEmpty() || clean.codePointCount(0, clean.length()) > 40)
            throw new CustomException(ErrorCode.INVALID_INPUT, "제목은 1~40자로 입력해 주세요.");
        if (!results.rename(memberId, sessionId, clean))
            throw new CustomException(ErrorCode.FORBIDDEN);
    }
}
