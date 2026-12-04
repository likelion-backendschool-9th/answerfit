package com.likelion.answerfit.user.adapter.out.persistence.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.likelion.answerfit.user.adapter.out.persistence.entity.UserJpaEntity;
import com.likelion.answerfit.user.domain.model.Role;

// UserJpaEntity의 @SQLRestriction 때문에 조회 쿼리는 탈퇴하지 않은 회원만 본다.
public interface UserJpaRepository extends JpaRepository<UserJpaEntity, Long> {

    @Query("select u from UserJpaEntity u where u.id = :id")
    Optional<UserJpaEntity> findActiveById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserJpaEntity u where u.id = :id")
    Optional<UserJpaEntity> findActiveByIdForUpdate(Long id);

    /** 인증 단계에서 읽은 관리 엔티티 대신 DB의 최신 한도 열을 읽는다. */
    @Query("select u.interviewLimit as custom, u.interviewUnlimited as unlimited from UserJpaEntity u where u.id = :id")
    Optional<InterviewLimitRow> findActiveInterviewLimit(Long id);

    interface InterviewLimitRow {
        Integer getCustom();
        boolean isUnlimited();
    }

    Optional<UserJpaEntity> findFirstByEmailIgnoreCaseOrderByIdAsc(String email);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByNickname(String nickname);

    @Modifying(flushAutomatically = true)
    @Query("update UserJpaEntity u set u.lastLoginAt = :at where u.id = :id")
    void updateLastLoginAt(Long id, Instant at);

    /** 관리자 지정·해제를 한 번에 하나씩 하도록 관리자 행을 모두 잠근다 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserJpaEntity u where u.role = com.likelion.answerfit.user.domain.model.Role.ADMIN")
    List<UserJpaEntity> lockAdmins();

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update UserJpaEntity u set u.role = :role, u.adminGrantedAt = :at, u.adminGrantedBy = :by where u.id = :id")
    void updateRole(Long id, Role role, Long by, Instant at);

    /** 바꾼 뒤 같은 트랜잭션에서 회원을 다시 읽어도 새 한도가 보이게 영속성 컨텍스트를 비운다 */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update UserJpaEntity u set u.interviewLimit = :limit, u.interviewUnlimited = :unlimited where u.id = :id")
    void updateInterviewLimit(Long id, Integer limit, boolean unlimited);
}
