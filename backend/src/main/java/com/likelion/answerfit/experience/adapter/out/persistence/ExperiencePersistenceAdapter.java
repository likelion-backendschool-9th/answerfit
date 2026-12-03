package com.likelion.answerfit.experience.adapter.out.persistence;

import com.likelion.answerfit.experience.adapter.out.persistence.entity.ExperienceJpaEntity;
import com.likelion.answerfit.experience.adapter.out.persistence.repository.ExperienceJpaRepository;
import com.likelion.answerfit.experience.application.port.out.ExperiencePort;
import com.likelion.answerfit.experience.domain.model.Experience;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.data.domain.PageRequest;

@Component
@RequiredArgsConstructor
public class ExperiencePersistenceAdapter implements ExperiencePort {

    private final ExperienceJpaRepository repository;

    @Override
    public List<Experience> findAllByUserId(Long userId) {
        return repository.findAllByUserIdOrderByIdAsc(userId).stream().map(ExperienceJpaEntity::toDomain).toList();
    }

    @Override
    public List<Experience> findRecentByUserId(Long userId, int limit) {
        if (limit <= 0) return List.of();
        var ids = repository.findRecentIdsByUserId(userId, PageRequest.of(0, limit));
        if (ids.isEmpty()) return List.of();
        return repository.findAllByUserIdAndIdInOrderByIdDesc(userId, ids).stream()
                .map(ExperienceJpaEntity::toDomain).toList();
    }

    @Override
    public Optional<Experience> findByIdAndUserId(Long experienceId, Long userId) {
        return repository.findByIdAndUserId(experienceId, userId).map(ExperienceJpaEntity::toDomain);
    }

    @Override
    public Optional<Experience> findByIdempotencyKey(Long userId, String idempotencyKey) {
        return repository.findByUserIdAndIdempotencyKey(userId, idempotencyKey).map(ExperienceJpaEntity::toDomain);
    }

    @Override
    public Experience create(Experience experience, String idempotencyKey) {
        return repository.saveAndFlush(ExperienceJpaEntity.from(experience, idempotencyKey)).toDomain();
    }

    @Override
    public Experience update(Experience experience) {
        ExperienceJpaEntity entity = repository.findByIdAndUserId(experience.getId(), experience.getUserId()).orElseThrow();
        entity.apply(experience);
        // 새 역량 행의 ID를 돌려주려면 INSERT가 나가야 한다
        return repository.saveAndFlush(entity).toDomain();
    }

    @Override
    public void delete(Experience experience) {
        repository.deleteById(experience.getId());
    }
}
