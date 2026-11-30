package com.likelion.answerfit.auth.domain.model;

/** 제공자가 준 회원 정보 중 가입에 쓰는 값. email과 nickname은 없을 수 있다. */
public record SocialUserInfo(String providerUserId, String email, boolean emailVerified, String nickname) {
}
