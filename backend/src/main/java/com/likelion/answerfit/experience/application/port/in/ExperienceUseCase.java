package com.likelion.answerfit.experience.application.port.in;

import com.likelion.answerfit.experience.domain.model.Experience;
import java.util.List;

/** 회원이 자기 경험을 읽고, 만들고, 고치고, 지운다. userId는 로그인한 회원이다 */
public interface ExperienceUseCase {

    List<Experience> list(Long userId);

    Experience create(Long userId, ExperienceCommand command);

    Experience update(Long userId, Long experienceId, ExperienceCommand command);

    void delete(Long userId, Long experienceId);
}
