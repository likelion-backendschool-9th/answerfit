package com.likelion.answerfit.experience.adapter.in.web;

import com.likelion.answerfit.experience.domain.model.ActivityType;
import com.likelion.answerfit.experience.domain.model.Experience;
import com.likelion.answerfit.experience.domain.model.Experience.Profile;
import java.time.LocalDate;
import java.util.List;

/** 화면의 Experience 타입과 같은 모양. 역량 행은 stories, 성과는 result다 */
public record ExperienceResponse(
        Long id,
        String title,
        ActivityType type,
        LocalDate startedOn,
        LocalDate endedOn,
        String organization,
        String role,
        List<StoryResponse> stories
) {

    public record StoryResponse(Long id, List<String> keywords, String content, String result) {
    }

    static ExperienceResponse from(Experience experience) {
        Profile profile = experience.getProfile();
        return new ExperienceResponse(experience.getId(), profile.title(), profile.type(), profile.startedOn(), profile.endedOn(),
                profile.organization(), profile.role(),
                experience.getDetails().stream()
                        .map(detail -> new StoryResponse(detail.getId(), detail.getKeywords(), detail.getContent(), detail.getPerformance()))
                        .toList());
    }
}
