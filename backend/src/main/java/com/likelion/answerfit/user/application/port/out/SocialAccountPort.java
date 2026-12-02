package com.likelion.answerfit.user.application.port.out;

import java.util.List;
import java.util.Optional;

import com.likelion.answerfit.user.domain.model.SocialAccount;
import com.likelion.answerfit.user.domain.model.SocialProvider;

/** 소셜 계정 저장소. (provider, providerUserId)가 유일하다 */
public interface SocialAccountPort {

    Optional<SocialAccount> findByProviderAndProviderUserId(SocialProvider provider, String providerUserId);

    SocialAccount save(SocialAccount account);

    List<SocialAccount> findAllByUserId(Long userId);

    /** 회원의 소셜 연결을 모두 지운다. 탈퇴할 때 쓴다 */
    void deleteAllByUserId(Long userId);

    void deleteByUserIdAndProvider(Long userId, SocialProvider provider);
}
