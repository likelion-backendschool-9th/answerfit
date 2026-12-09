package com.likelion.answerfit.user.application.port.in;

/** 회원의 계정당 면접 이용 현황. docs/backend/user/interview-limit.md */
public interface UsageUseCase {

    /** 탈퇴했거나 없는 회원이면 UNAUTHORIZED */
    UsageView getUsage(Long userId);

    /** 호출자의 저장 트랜잭션에서 회원을 잠그고 최종 한도를 확인한다. 잠금은 저장 완료까지 유지한다. */
    void requireRemainingForUpdate(Long userId);

    /** interviewLimit과 remaining은 무제한이면 null이다. remaining은 0 밑으로 내려가지 않는다 */
    record UsageView(Integer interviewLimit, long used, Long remaining) {

        public boolean exhausted() {
            return remaining != null && remaining <= 0;
        }
    }
}
