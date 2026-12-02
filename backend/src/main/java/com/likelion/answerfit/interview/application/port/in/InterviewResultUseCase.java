package com.likelion.answerfit.interview.application.port.in;

import com.likelion.answerfit.interview.domain.model.InterviewResultView;

public interface InterviewResultUseCase {
    InterviewResultView get(long memberId, long sessionId);

    InterviewResultView.Progress progress(long memberId, long sessionId);

    void rename(long memberId, long sessionId, String title);
}
