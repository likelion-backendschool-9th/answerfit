package com.likelion.answerfit.user.adapter.out.persistence.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.likelion.answerfit.user.adapter.out.persistence.entity.UserJpaEntity;

// UserJpaEntity의 @SQLRestriction 때문에 조회 쿼리는 탈퇴하지 않은 회원만 본다.
public interface UserJpaRepository extends JpaRepository<UserJpaEntity, Long> {

    @Query("select u from UserJpaEntity u where u.id = :id")
    Optional<UserJpaEntity> findActiveById(Long id);

    Optional<UserJpaEntity> findFirstByEmailIgnoreCaseOrderByIdAsc(String email);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByNickname(String nickname);

    @Modifying(flushAutomatically = true)
    @Query("update UserJpaEntity u set u.lastLoginAt = :at where u.id = :id")
    void updateLastLoginAt(Long id, Instant at);

    @Modifying(flushAutomatically = true)
    @Query("update UserJpaEntity u set u.dailyInterviewLimit = :limit where u.id = :id")
    void updateDailyInterviewLimit(Long id, Integer limit);

    @Query("select u.dailyInterviewLimit from UserJpaEntity u where u.id = :id")
    Optional<Integer> findDailyInterviewLimit(Long id);
}
