package com.likelion.answerfit.question.admin.application.port.out;

import com.likelion.answerfit.question.admin.application.port.out.AdminQuestionStore.Snapshot;

/** 기록은 호출자의 질문 변경 트랜잭션에 참여한다. */
public interface AdminAnswerQueue {
    boolean available();
    String enqueue(Snapshot question);
}
