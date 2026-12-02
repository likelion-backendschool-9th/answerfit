package com.likelion.answerfit.interview.application.port.in;

import java.time.LocalDate;
import java.util.List;

import com.likelion.answerfit.interview.entity.CompanyType;
import com.likelion.answerfit.interview.entity.InterviewType;
import com.likelion.answerfit.interview.entity.RunMode;

public interface InterviewProgressUseCase {

    long create(long memberId, Setup setup);

    /** 진행 중인 본인 면접이 아니면 null */
    InterviewView get(long memberId, long sessionId);

    /** 꼬리질문이 있으면 돌려준다. transcript가 비면 꼬리질문을 만들지 않는다. */
    QuestionView answer(long memberId, long sessionId, long questionId, int seconds, String transcript);

    void finish(long memberId, long sessionId);

    /** groupId는 경험 면접에만 쓴다. deleteAfter가 지나면 영상을 지운다. */
    record Setup(CompanyType company, RunMode mode, InterviewType type, int count, Long groupId, LocalDate deleteAfter) {}

    record QuestionView(long id, String category, String text, String hint) {}

    record InterviewView(long id, RunMode mode, InterviewType type, List<QuestionView> questions) {}
}
