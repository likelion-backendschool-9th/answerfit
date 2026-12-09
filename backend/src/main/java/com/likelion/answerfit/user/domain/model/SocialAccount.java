package com.likelion.answerfit.user.domain.model;

import java.util.Objects;

/** 회원에 연결된 소셜 계정. 제공자의 회원번호(providerUserId)로 찾는다 */
public class SocialAccount {

    private final Long id;
    private final Long userId;
    private final SocialProvider provider;
    private final String providerUserId;
    private final String providerEmail;

    private SocialAccount(Long id, Long userId, SocialProvider provider, String providerUserId, String providerEmail) {
        this.id = id;
        this.userId = Objects.requireNonNull(userId);
        this.provider = Objects.requireNonNull(provider);
        if (providerUserId == null || providerUserId.isBlank()) {
            throw new IllegalArgumentException("제공자 회원번호는 필수입니다.");
        }
        this.providerUserId = providerUserId;
        this.providerEmail = providerEmail;
    }

    public static SocialAccount link(Long userId, SocialProvider provider, String providerUserId, String providerEmail) {
        return new SocialAccount(null, userId, provider, providerUserId, providerEmail);
    }

    public static SocialAccount restore(Long id, Long userId, SocialProvider provider, String providerUserId, String providerEmail) {
        return new SocialAccount(Objects.requireNonNull(id), userId, provider, providerUserId, providerEmail);
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public SocialProvider getProvider() {
        return provider;
    }

    public String getProviderUserId() {
        return providerUserId;
    }

    public String getProviderEmail() {
        return providerEmail;
    }
}
