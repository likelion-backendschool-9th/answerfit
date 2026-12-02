package com.likelion.answerfit.interview.application.port.out;

import com.likelion.answerfit.interview.domain.model.InterviewResultView;

import java.util.Optional;

public interface InterviewResultPort {
    Optional<InterviewResultView> get(long memberId, long sessionId);

    Optional<InterviewResultView.Progress> progress(long memberId, long sessionId);

    boolean rename(long memberId, long sessionId, String title);
}
