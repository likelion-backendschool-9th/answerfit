package com.likelion.answerfit.experience.application.port.out;

import com.likelion.answerfit.experience.domain.model.Experience;
import java.util.List;
import java.util.Optional;

/** 경험 저장소. 경험과 역량 행은 만든 순서로 돌려준다 */
public interface ExperiencePort {

    List<Experience> findAllByUserId(Long userId);

    Optional<Experience> findByIdAndUserId(Long experienceId, Long userId);

    /** 저장하고 서버가 만든 ID가 붙은 경험을 돌려준다 */
    Experience save(Experience experience);

    void delete(Experience experience);
}
