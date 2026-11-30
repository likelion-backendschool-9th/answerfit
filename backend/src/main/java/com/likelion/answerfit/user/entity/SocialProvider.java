package com.likelion.answerfit.user.entity;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum SocialProvider {
    GITHUB("GitHub"),
    KAKAO("카카오"),
    GOOGLE("구글");

    /** 안내 문장에 쓰는 이름 */
    private final String displayName;

    /** API 경로의 제공자 이름(`kakao`, `google`, `github`)으로 찾는다 */
    public static Optional<SocialProvider> fromPath(String path) {
        return Arrays.stream(values())
                .filter(provider -> provider.name().toLowerCase(Locale.ROOT).equals(path))
                .findFirst();
    }
}
