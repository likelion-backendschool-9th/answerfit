package com.likelion.answerfit.user.adapter.out.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.adapter.out.persistence.entity.UserJpaEntity;
import com.likelion.answerfit.user.adapter.out.persistence.repository.UserJpaRepository;
import com.likelion.answerfit.user.application.exception.DuplicateUserException;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.User;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class UserPersistenceAdapter implements UserPort {

    /** 운영 DDL의 부분 유니크 인덱스 이름 */
    static final String EMAIL_CONSTRAINT = "users_active_email_uq";
    static final String NICKNAME_CONSTRAINT = "users_active_nickname_uq";

    private final UserJpaRepository repository;

    @Override
    public Optional<User> findActiveById(Long userId) {
        return repository.findActiveById(userId).map(UserJpaEntity::toDomain);
    }

    @Override
    public Optional<User> findActiveByIdForUpdate(Long userId) {
        return repository.findActiveByIdForUpdate(userId).map(UserJpaEntity::toDomain);
    }

    @Override
    public Optional<User> findActiveByEmail(String email) {
        return repository.findFirstByEmailIgnoreCaseOrderByIdAsc(email).map(UserJpaEntity::toDomain);
    }

    @Override
    public boolean existsByEmail(String email) {
        return repository.existsByEmailIgnoreCase(email);
    }

    @Override
    public void changeInterviewLimit(Long userId, Integer limit, boolean unlimited) {
        repository.updateInterviewLimit(userId, unlimited ? null : limit, unlimited);
    }

    @Override
    public Optional<InterviewLimitSetting> findActiveInterviewLimit(Long userId) {
        return repository.findActiveInterviewLimit(userId)
                .map(row -> new InterviewLimitSetting(row.getCustom(), row.isUnlimited()));
    }

    @Override
    public Set<Long> lockAdminIds() {
        return repository.lockAdmins().stream().map(UserJpaEntity::getId).collect(Collectors.toSet());
    }

    @Override
    public void changeRole(Long userId, Role role, Long grantedBy, Instant grantedAt) {
        repository.updateRole(userId, role, grantedBy, grantedAt);
    }

    @Override
    public void recordLogin(Long userId, Instant at) {
        repository.updateLastLoginAt(userId, at);
    }

    @Override
    public boolean existsByNickname(String nickname) {
        return repository.existsByNickname(nickname);
    }

    @Override
    public User save(User user) {
        UserJpaEntity entity;
        if (user.getId() == null) {
            entity = UserJpaEntity.from(user);
        } else {
            entity = repository.findById(user.getId()).orElseThrow();
            entity.apply(user);
        }
        try {
            // 유일 조건 위반을 여기서 알고, 새 회원의 ID를 돌려주려면 INSERT가 나가야 한다
            return repository.saveAndFlush(entity).toDomain();
        } catch (DataIntegrityViolationException exception) {
            if (exception.getCause() instanceof ConstraintViolationException violation) {
                if (EMAIL_CONSTRAINT.equals(violation.getConstraintName())) {
                    throw new DuplicateUserException(ErrorCode.DUPLICATE_EMAIL);
                }
                if (NICKNAME_CONSTRAINT.equals(violation.getConstraintName())) {
                    throw new DuplicateUserException(ErrorCode.DUPLICATE_NICKNAME);
                }
            }
            throw exception;
        }
    }
}
