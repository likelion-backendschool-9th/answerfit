package com.likelion.answerfit.user.domain.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** 저장 배열을 한 번 복사한 사진 응답. contents는 읽기 전용으로 사용한다. */
public record ProfilePhoto(String version, String mediaType, byte[] contents) {
    public ProfilePhoto {
        contents = contents.clone();
    }

    /** 저장소 키 자체를 응답에 노출하지 않는 버전. */
    public static String versionOf(String imageKey) {
        if (imageKey == null) return null;
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(imageKey.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
