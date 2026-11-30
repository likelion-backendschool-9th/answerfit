package com.likelion.answerfit.user.domain.model;

public enum SocialProvider {
    GITHUB("GitHub"),
    KAKAO("카카오"),
    GOOGLE("구글");

    private final String displayName;

    SocialProvider(String displayName) {
        this.displayName = displayName;
    }

    /** 안내 문장에 쓰는 이름 */
    public String getDisplayName() {
        return displayName;
    }
}
