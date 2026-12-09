package com.likelion.answerfit.experience.application.port.in;

import com.likelion.answerfit.experience.domain.model.Experience;
import com.likelion.answerfit.global.search.SearchHits;
import java.util.List;

/** 회원이 자기 경험을 읽고, 만들고, 고치고, 지운다. userId는 로그인한 회원이다 */
public interface ExperienceUseCase {

    List<Experience> list(Long userId);

    /** 제목·기관·역할·역량 내용·성과에 검색어나 그 비슷한 말이 든 경험 */
    SearchHits<Long> search(Long userId, String query);

    /** idempotencyKey가 같은 요청이 다시 오면 새로 만들지 않고 먼저 만든 경험을 그대로 돌려준다. 없으면(null) 늘 새로 만든다 */
    Experience create(Long userId, ExperienceCommand command, String idempotencyKey);

    Experience update(Long userId, Long experienceId, ExperienceCommand command);

    void delete(Long userId, Long experienceId);
}
