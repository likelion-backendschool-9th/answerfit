package com.likelion.answerfit.user.application.port.out;

import java.util.Optional;
import com.likelion.answerfit.user.domain.model.ProfilePhoto;

/** 프로필 사진 저장소 */
public interface ProfileImagePort {

    Optional<ProfilePhoto> find(String imageKey);

    void save(String imageKey, String mediaType, byte[] contents);

    /** 없는 사진이면 아무것도 하지 않는다 */
    void delete(String imageKey);
}
