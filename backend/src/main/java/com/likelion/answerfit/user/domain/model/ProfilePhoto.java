package com.likelion.answerfit.user.domain.model;

/** 검증 후 저장된 프로필 사진. 외부에서 바이트 배열을 바꾸지 못하게 복사한다. */
public record ProfilePhoto(String mediaType, byte[] contents) {
    public ProfilePhoto {
        contents = contents.clone();
    }

    @Override
    public byte[] contents() {
        return contents.clone();
    }
}
