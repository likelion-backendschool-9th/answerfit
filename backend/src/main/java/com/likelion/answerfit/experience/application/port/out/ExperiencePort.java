package com.likelion.answerfit.experience.application.port.out;

import com.likelion.answerfit.experience.domain.model.Experience;
import java.util.List;
import java.util.Optional;

/** 경험 저장소. 경험과 역량 행은 만든 순서로 돌려준다 */
public interface ExperiencePort {

    List<Experience> findAllByUserId(Long userId);

    /** 최근 등록 순으로 limit개만 조회하며, 선택한 경험의 상세만 읽는다. */
    List<Experience> findRecentByUserId(Long userId, int limit);

    Optional<Experience> findByIdAndUserId(Long experienceId, Long userId);

    Optional<Experience> findByIdempotencyKey(Long userId, String idempotencyKey);

    /** 새 경험을 만들고 서버가 만든 ID가 붙은 경험을 돌려준다. idempotencyKey는 없으면 null이다 */
    Experience create(Experience experience, String idempotencyKey);

    /** 있는 경험을 고치고 새 역량 행에 ID가 붙은 경험을 돌려준다 */
    Experience update(Experience experience);

    void delete(Experience experience);
}
