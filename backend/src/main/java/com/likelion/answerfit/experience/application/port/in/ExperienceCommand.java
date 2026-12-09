package com.likelion.answerfit.experience.application.port.in;

import com.likelion.answerfit.experience.domain.model.ActivityType;
import java.time.LocalDate;
import java.util.List;

/** 경험을 만들거나 고칠 때 받는 값. 규칙 검사는 도메인이 한다 */
public record ExperienceCommand(
        String title,
        ActivityType type,
        LocalDate startedOn,
        LocalDate endedOn,
        String organization,
        String role,
        List<Detail> details
) {

    /** 역량 행. id가 null이면 새 행이다 */
    public record Detail(Long id, List<String> keywords, String content, String performance) {
    }
}
