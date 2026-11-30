package com.likelion.answerfit.experience.adapter.out.persistence.repository;

import com.likelion.answerfit.experience.adapter.out.persistence.entity.ExperienceJpaEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExperienceJpaRepository extends JpaRepository<ExperienceJpaEntity, Long> {

    /** 역량 행을 함께 읽어 경험마다 따로 묻지 않는다 */
    @EntityGraph(attributePaths = "details")
    List<ExperienceJpaEntity> findAllByUserIdOrderByIdAsc(Long userId);

    Optional<ExperienceJpaEntity> findByIdAndUserId(Long id, Long userId);

    Optional<ExperienceJpaEntity> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);
}
