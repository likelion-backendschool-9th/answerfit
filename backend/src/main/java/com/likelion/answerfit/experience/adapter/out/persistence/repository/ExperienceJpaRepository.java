package com.likelion.answerfit.experience.adapter.out.persistence.repository;

import com.likelion.answerfit.experience.adapter.out.persistence.entity.ExperienceJpaEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Pageable;

public interface ExperienceJpaRepository extends JpaRepository<ExperienceJpaEntity, Long> {

    /** 역량 행을 함께 읽어 경험마다 따로 묻지 않는다 */
    @EntityGraph(attributePaths = "details")
    List<ExperienceJpaEntity> findAllByUserIdOrderByIdAsc(Long userId);

    // 컬렉션 fetch join에 페이지 제한을 걸면 메모리에서 잘리므로 ID부터 SQL로 제한한다.
    @Query("select e.id from ExperienceJpaEntity e where e.userId = :userId order by e.id desc")
    List<Long> findRecentIdsByUserId(Long userId, Pageable page);

    @EntityGraph(attributePaths = "details")
    List<ExperienceJpaEntity> findAllByUserIdAndIdInOrderByIdDesc(Long userId, List<Long> ids);

    Optional<ExperienceJpaEntity> findByIdAndUserId(Long id, Long userId);

    Optional<ExperienceJpaEntity> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);
}
