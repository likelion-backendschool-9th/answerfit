package com.likelion.answerfit.user.adapter.out.persistence;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

import org.springframework.stereotype.Component;

import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.adapter.out.persistence.entity.UserSocialAccountJpaEntity;
import com.likelion.answerfit.user.adapter.out.persistence.repository.UserJpaRepository;
import com.likelion.answerfit.user.adapter.out.persistence.repository.UserSocialAccountJpaRepository;
import com.likelion.answerfit.user.application.exception.DuplicateUserException;
import com.likelion.answerfit.user.application.port.out.SocialAccountPort;
import com.likelion.answerfit.user.domain.model.SocialAccount;
import com.likelion.answerfit.user.domain.model.SocialProvider;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class SocialAccountPersistenceAdapter implements SocialAccountPort {

    /** (provider, provider_user_id) 유일 조건. H2는 이름을 대문자로 바꾸고 뒤에 정보를 붙이므로 포함 여부로 본다 */
    static final String PROVIDER_USER_CONSTRAINT = "uk_user_social_accounts_provider_user";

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
        try {
            return repository.saveAndFlush(UserSocialAccountJpaEntity.from(account, user)).toDomain();
        } catch (DataIntegrityViolationException exception) {
            if (isProviderUserConflict(exception)) {
                throw new DuplicateUserException(ErrorCode.SERVER_ERROR);
            }
            throw exception;
        }
    }

    private static boolean isProviderUserConflict(DataIntegrityViolationException exception) {
        return exception.getCause() instanceof ConstraintViolationException violation
                && violation.getConstraintName() != null
                && violation.getConstraintName().toLowerCase(Locale.ROOT).contains(PROVIDER_USER_CONSTRAINT);
    }

    @Override
    public List<SocialAccount> findAllByUserId(Long userId) {
        return repository.findAllByUserIdOrderById(userId).stream().map(UserSocialAccountJpaEntity::toDomain).toList();
    }

    @Override
    public void deleteByUserIdAndProvider(Long userId, SocialProvider provider) {
        repository.deleteByUserIdAndProvider(userId, provider);
    }

    @Override
    public void deleteAllByUserId(Long userId) {
        repository.deleteAllByUserId(userId);
    }
}
