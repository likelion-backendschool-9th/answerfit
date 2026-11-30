package com.likelion.answerfit.user.adapter.out.persistence;

import java.util.Optional;

import org.springframework.stereotype.Component;

import com.likelion.answerfit.user.adapter.out.persistence.entity.UserSocialAccountJpaEntity;
import com.likelion.answerfit.user.adapter.out.persistence.repository.UserJpaRepository;
import com.likelion.answerfit.user.adapter.out.persistence.repository.UserSocialAccountJpaRepository;
import com.likelion.answerfit.user.application.port.out.SocialAccountPort;
import com.likelion.answerfit.user.domain.model.SocialAccount;
import com.likelion.answerfit.user.domain.model.SocialProvider;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class SocialAccountPersistenceAdapter implements SocialAccountPort {

    private final UserSocialAccountJpaRepository repository;
    private final UserJpaRepository userRepository;

    @Override
    public Optional<SocialAccount> findByProviderAndProviderUserId(SocialProvider provider, String providerUserId) {
        return repository.findByProviderAndProviderUserId(provider, providerUserId).map(UserSocialAccountJpaEntity::toDomain);
    }

    @Override
    public SocialAccount save(SocialAccount account) {
        // 회원 행은 읽지 않고 외래 키만 건다
        var user = userRepository.getReferenceById(account.getUserId());
        return repository.saveAndFlush(UserSocialAccountJpaEntity.from(account, user)).toDomain();
    }
}
