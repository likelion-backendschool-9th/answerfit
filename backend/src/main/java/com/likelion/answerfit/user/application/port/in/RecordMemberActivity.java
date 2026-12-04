package com.likelion.answerfit.user.application.port.in;

/** 인증된 요청을 보낸 회원을 그날(한국 날짜)의 활성 회원으로 남긴다. docs/backend/stats/README.md */
public interface RecordMemberActivity {

    void markActive(long userId);
}
