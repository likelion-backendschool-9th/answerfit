package com.likelion.answerfit.auth.application.port.out;

import com.likelion.answerfit.user.domain.model.Role;

/** 우리 서비스의 액세스 토큰을 발급한다 */
public interface AccessTokenPort {

    /** subject는 회원 id, role 클레임은 USER·ADMIN */
    String issue(Long userId, Role role);
}
