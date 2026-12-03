package com.likelion.answerfit.user.application.port.in;

import java.util.List;

import com.likelion.answerfit.user.domain.model.SocialProvider;

/**
 * 계정 설정 화면의 내 정보. hasPassword가 false면 소셜 전용 회원이다.
 * links는 모든 제공자를 로그인 화면과 같은 순서(구글, GitHub, 카카오)로 담고, 연결하지 않은 제공자는 account가 null이다
 */
public record ProfileView(String nickname, String email, boolean hasPassword, List<LinkedLogin> links, String photoVersion) {

    /** account는 연결된 제공자 계정의 이메일이다 */
    public record LinkedLogin(SocialProvider provider, String account) {
    }
}
