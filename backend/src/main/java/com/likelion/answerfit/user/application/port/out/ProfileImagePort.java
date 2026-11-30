package com.likelion.answerfit.user.application.port.out;

/** 프로필 사진 저장소 */
public interface ProfileImagePort {

    void save(String imageKey, String mediaType, byte[] contents);
}
