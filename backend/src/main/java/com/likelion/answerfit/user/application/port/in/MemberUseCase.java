package com.likelion.answerfit.user.application.port.in;

import java.util.Optional;

import com.likelion.answerfit.user.domain.model.User;

/** 로그인한 회원을 읽는다. userId는 토큰의 subject다 */
public interface MemberUseCase {

    /** 탈퇴했거나 없는 회원이면 UNAUTHORIZED */
    User getMe(Long userId);

    /** 탈퇴하지 않은 회원. 다른 도메인이 토큰의 회원을 확인할 때 쓴다 */
    Optional<User> findActiveMember(Long userId);
}
