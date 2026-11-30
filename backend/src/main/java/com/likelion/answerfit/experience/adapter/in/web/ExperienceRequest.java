package com.likelion.answerfit.experience.adapter.in.web;

import com.likelion.answerfit.experience.application.port.in.ExperienceCommand;
import com.likelion.answerfit.experience.domain.model.ActivityType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

/** 경험 만들기·고치기 본문. 길이와 기간 같은 규칙은 앞뒤 공백을 지운 뒤 도메인이 검사한다 */
public record ExperienceRequest(
        @NotBlank String title,
        ActivityType type,
        LocalDate startedOn,
        LocalDate endedOn,
        String organization,
        String role,
        @NotNull @Size(min = 1, max = 20) List<@NotNull @Valid StoryRequest> stories
) {

    /** 역량 행. id가 null이면 새 행이다 */
    public record StoryRequest(Long id, List<String> keywords, String content, String result) {
    }

    ExperienceCommand toCommand() {
        return new ExperienceCommand(title, type, startedOn, endedOn, organization, role,
                stories.stream().map(story -> new ExperienceCommand.Detail(story.id(), story.keywords(), story.content(), story.result())).toList());
    }
}
