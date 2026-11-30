package com.likelion.answerfit.user.adapter.out.persistence.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.likelion.answerfit.user.adapter.out.persistence.entity.UserSocialAccountJpaEntity;
import com.likelion.answerfit.user.domain.model.SocialProvider;

public interface UserSocialAccountJpaRepository extends JpaRepository<UserSocialAccountJpaEntity, Long> {

    Optional<UserSocialAccountJpaEntity> findByProviderAndProviderUserId(SocialProvider provider, String providerUserId);

    List<UserSocialAccountJpaEntity> findAllByUserIdOrderById(Long userId);
}
