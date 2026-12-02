package com.likelion.answerfit.user.application.port.out;

import java.time.Instant;
import java.util.Map;

/** 다른 도메인에 남긴 회원 활동 수. 회원 ID → 수이고, 없는 회원은 0이다 */
public interface MemberActivityPort {

    /** 지우지 않은, 회원이 등록한 질문 수 */
    Map<Long, Long> questionCountsByMember();

    /** 회원이 본 면접 회차 수. 취소했거나 지운 회차는 빠진다 */
    Map<Long, Long> interviewCountsByMember();

    /** from 이후 시작한 면접 회차 수. 취소했거나 지운 회차는 빠진다 */
    long countInterviewsSince(Instant from);

    /** 회원이 from 이후 시작한 면접 회차 수. 하루 이용 한도에 쓴다. 취소했거나 지운 회차도 센다 */
    long countInterviewsSince(Long userId, Instant from);
}
