package com.likelion.answerfit.user.application.port.in;

/** 인증된 요청을 보낸 회원을 그날(한국 날짜)의 활성 회원으로 남긴다. docs/backend/stats/README.md */
public interface RecordMemberActivity {

    void markActive(long userId);

    /** 보관 기간(오늘 포함 90일)이 지난 기록을 지우고 지운 수를 준다. 통계 화면이 보는 가장 긴 기간과 같다 */
    int purgeExpired();
}
