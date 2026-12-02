package com.likelion.answerfit.user.adapter.out.persistence.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.likelion.answerfit.user.adapter.out.persistence.entity.UserSocialAccountJpaEntity;
import com.likelion.answerfit.user.domain.model.SocialProvider;

public interface UserSocialAccountJpaRepository extends JpaRepository<UserSocialAccountJpaEntity, Long> {

    Optional<UserSocialAccountJpaEntity> findByProviderAndProviderUserId(SocialProvider provider, String providerUserId);

    List<UserSocialAccountJpaEntity> findAllByUserIdOrderById(Long userId);

    @Modifying(flushAutomatically = true)
    @Query("delete from UserSocialAccountJpaEntity a where a.user.id = :userId and a.provider = :provider")
    void deleteByUserIdAndProvider(Long userId, SocialProvider provider);

    /** 한 번의 DELETE로 지운다 */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from UserSocialAccountJpaEntity a where a.user.id = :userId")
    void deleteAllByUserId(Long userId);
}
