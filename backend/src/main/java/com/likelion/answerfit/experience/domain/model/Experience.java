package com.likelion.answerfit.experience.domain.model;

import com.likelion.answerfit.experience.domain.exception.InvalidExperienceException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 회원의 경험 하나와 그 역량 행들 */
public class Experience {

    static final int TITLE_MAX = 100;
    static final int SHORT_MAX = 100;
    static final int DETAILS_MAX = 20;

    private final Long id;
    private final Long userId;
    private Profile profile;
    private final List<ExperienceDetail> details;

    private Experience(Long id, Long userId, Profile profile, List<ExperienceDetail> details) {
        this.id = id;
        this.userId = Objects.requireNonNull(userId);
        this.profile = profile;
        this.details = details;
    }

    /** 새 경험. 역량 행은 모두 새 행이어야 한다 */
    public static Experience create(Long userId, Profile profile, List<ExperienceDetail> details) {
        Profile validated = profile.validated();
        checkCount(details);
        if (details.stream().anyMatch(detail -> detail.getId() != null)) {
            throw new InvalidExperienceException("새 경험의 역량 행에는 ID를 보낼 수 없습니다.");
        }
        return new Experience(null, userId, validated, new ArrayList<>(details));
    }

    /** 저장소에서 읽은 경험. 저장할 때 이미 검사를 통과했다 */
    public static Experience restore(Long id, Long userId, Profile profile, List<ExperienceDetail> details) {
        return new Experience(Objects.requireNonNull(id), userId, profile, new ArrayList<>(details));
    }

    /**
     * 경험 전체를 받은 값으로 바꾼다. 역량 행은 id가 있으면 고치고, 없으면 새로 만들고, 요청에 없는 행은 지운다.
     * 모두 검사한 뒤에 바꾸므로 규칙을 어기면 아무것도 바뀌지 않는다.
     */
    public void update(Profile profile, List<ExperienceDetail> requested) {
        Profile validated = profile.validated();
        checkCount(requested);
        Map<Long, ExperienceDetail> current = details.stream().collect(Collectors.toMap(ExperienceDetail::getId, Function.identity()));
        Set<Long> seen = new HashSet<>();
        for (ExperienceDetail detail : requested) {
            if (detail.getId() != null && (!current.containsKey(detail.getId()) || !seen.add(detail.getId()))) {
                throw new InvalidExperienceException("이 경험의 역량 행이 아니거나 겹친 ID가 있습니다: " + detail.getId());
            }
        }

        List<ExperienceDetail> next = new ArrayList<>();
        for (ExperienceDetail detail : requested) {
            if (detail.getId() == null) {
                next.add(detail);
            } else {
                ExperienceDetail existing = current.get(detail.getId());
                existing.change(detail);
                next.add(existing);
            }
        }
        this.profile = validated;
        details.clear();
        details.addAll(next);
    }

    public boolean isOwnedBy(Long userId) {
        return this.userId.equals(userId);
    }

    private static void checkCount(List<ExperienceDetail> details) {
        if (details == null || details.isEmpty() || details.size() > DETAILS_MAX) {
            throw new InvalidExperienceException("역량 행은 1개부터 " + DETAILS_MAX + "개까지입니다.");
        }
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public Profile getProfile() {
        return profile;
    }

    public List<ExperienceDetail> getDetails() {
        return Collections.unmodifiableList(details);
    }

    /** 역량 행을 뺀 경험의 값. 제목 말고는 비워도 된다 */
    public record Profile(String title, ActivityType type, LocalDate startedOn, LocalDate endedOn, String organization, String role) {

        Profile validated() {
            String trimmedTitle = title == null ? "" : title.strip();
            if (trimmedTitle.isEmpty()) {
                throw new InvalidExperienceException("제목을 적어 주세요.");
            }
            if (trimmedTitle.length() > TITLE_MAX) {
                throw new InvalidExperienceException("제목은 " + TITLE_MAX + "자까지 적을 수 있습니다.");
            }
            if (endedOn != null && startedOn == null) {
                throw new InvalidExperienceException("시작일 없이 종료일만 있습니다.");
            }
            if (endedOn != null && endedOn.isBefore(startedOn)) {
                throw new InvalidExperienceException("종료일은 시작일 이후여야 합니다.");
            }
            return new Profile(trimmedTitle, type, startedOn, endedOn, Text.limit(organization, SHORT_MAX, "소속"), Text.limit(role, SHORT_MAX, "역할"));
        }
    }
}
