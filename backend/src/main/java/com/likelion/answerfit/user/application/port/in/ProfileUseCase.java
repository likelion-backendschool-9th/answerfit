package com.likelion.answerfit.user.application.port.in;

import java.util.Optional;
import com.likelion.answerfit.user.domain.model.ProfilePhoto;

/** 로그인한 회원의 계정 설정. userId는 토큰의 subject이고, 탈퇴했거나 없는 회원이면 UNAUTHORIZED */
public interface ProfileUseCase {

    ProfileView getProfile(Long userId);

    /** 본인 사진만 반환한다. 사진이 없거나 저장된 원본이 없으면 빈 값이다. */
    Optional<ProfilePhoto> getPhoto(Long userId);

    /** 다른 회원이 쓰는 닉네임이면 DUPLICATE_NICKNAME. 사진이 바뀌면 예전 사진은 지운다 */
    void updateProfile(Long userId, UpdateProfileCommand command);

    /** 비밀번호가 없는 소셜 전용 회원은 PASSWORD_NOT_SET, 현재 비밀번호가 틀리면 PASSWORD_MISMATCH */
    void changePassword(Long userId, String currentPassword, String newPassword);
}
