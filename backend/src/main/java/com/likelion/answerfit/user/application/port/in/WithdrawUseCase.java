package com.likelion.answerfit.user.application.port.in;

/** 회원 탈퇴. userId는 토큰의 subject다 */
public interface WithdrawUseCase {

    /**
     * 탈퇴시킨다. 소셜 연결 기록과 프로필 사진도 지워서, 같은 소셜 계정·이메일로 다시 가입하면 새 회원이 된다.
     * 탈퇴했거나 없는 회원이면 UNAUTHORIZED
     */
    void withdraw(Long userId);
}
