package com.likelion.answerfit.experience.application.service;

import com.likelion.answerfit.experience.application.exception.ExperienceNotFoundException;
import com.likelion.answerfit.experience.application.port.in.ExperienceCommand;
import com.likelion.answerfit.experience.application.port.in.ExperienceUseCase;
import com.likelion.answerfit.experience.application.port.out.ExperiencePort;
import com.likelion.answerfit.experience.domain.exception.InvalidExperienceException;
import com.likelion.answerfit.experience.domain.model.Experience;
import com.likelion.answerfit.experience.domain.model.Experience.Profile;
import com.likelion.answerfit.experience.domain.model.ExperienceDetail;
import com.likelion.answerfit.global.search.SearchHits;
import com.likelion.answerfit.global.search.SearchKeyword;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ExperienceService implements ExperienceUseCase {

    private static final int IDEMPOTENCY_KEY_MAX = 64;

    private final ExperiencePort experiencePort;

    @Override
    public List<Experience> list(Long userId) {
        return experiencePort.findAllByUserId(userId);
    }

    // shortcut: 회원 한 명의 경험(최대 수십 개)을 메모리에서 거른다. 많아지면 DB 검색으로 옮긴다
    @Override
    public SearchHits<Long> search(Long userId, String query) {
        SearchKeyword keyword = SearchKeyword.of(query);
        List<Long> ids = list(userId).stream()
                .filter(experience -> keyword.isEmpty() || matches(keyword, experience))
                .map(Experience::getId)
                .toList();
        return new SearchHits<>(ids, keyword.interpreted());
    }

    private static boolean matches(SearchKeyword keyword, Experience experience) {
        Profile profile = experience.getProfile();
        return keyword.matches(profile.title(), profile.organization(), profile.role())
                || experience.getDetails().stream().anyMatch(detail -> keyword.matches(detail.getContent(), detail.getPerformance()));
    }

    @Override
    @Transactional
    public Experience create(Long userId, ExperienceCommand command, String idempotencyKey) {
        if (idempotencyKey == null) {
            return experiencePort.create(Experience.create(userId, profileOf(command), detailsOf(command)), null);
        }
        if (idempotencyKey.isBlank() || idempotencyKey.length() > IDEMPOTENCY_KEY_MAX) {
            throw new InvalidExperienceException("Idempotency-Key는 1자부터 " + IDEMPOTENCY_KEY_MAX + "자까지입니다.");
        }
        // shortcut: 같은 키가 동시에 오면 늦은 쪽은 유일 제약에 걸려 500이다. 다시 보내면 먼저 만든 경험을 받는다
        return experiencePort.findByIdempotencyKey(userId, idempotencyKey)
                .orElseGet(() -> experiencePort.create(Experience.create(userId, profileOf(command), detailsOf(command)), idempotencyKey));
    }

    @Override
    @Transactional
    public Experience update(Long userId, Long experienceId, ExperienceCommand command) {
        Experience experience = find(userId, experienceId);
        experience.update(profileOf(command), detailsOf(command));
        return experiencePort.update(experience);
    }

    @Override
    @Transactional
    public void delete(Long userId, Long experienceId) {
        experiencePort.delete(find(userId, experienceId));
    }

    private Experience find(Long userId, Long experienceId) {
        return experiencePort.findByIdAndUserId(experienceId, userId).orElseThrow(ExperienceNotFoundException::new);
    }

    private static Profile profileOf(ExperienceCommand command) {
        return new Profile(command.title(), command.type(), command.startedOn(), command.endedOn(), command.organization(), command.role());
    }

    private static List<ExperienceDetail> detailsOf(ExperienceCommand command) {
        return command.details() == null ? List.of() : command.details().stream()
                .map(detail -> ExperienceDetail.of(detail.id(), detail.keywords(), detail.content(), detail.performance()))
                .toList();
    }
}
