package com.likelion.answerfit.experience.domain.model;

import com.likelion.answerfit.experience.domain.exception.InvalidExperienceException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** 경험 하나의 역량 행. 키워드, 활동 내용, 성과 */
public class ExperienceDetail {

    static final int KEYWORDS_MAX = 20;
    static final int KEYWORD_MAX = 20;
    static final int TEXT_MAX = 5000;

    private final Long id;
    private List<String> keywords;
    private String content;
    private String performance;

    private ExperienceDetail(Long id, List<String> keywords, String content, String performance) {
        this.id = id;
        this.keywords = keywords;
        this.content = content;
        this.performance = performance;
    }

    /** 요청으로 받은 역량 행. id가 없으면 새 행, 있으면 그 행을 고치라는 뜻이다. 값은 여기서 다듬고 검사한다 */
    public static ExperienceDetail of(Long id, List<String> keywords, String content, String performance) {
        return new ExperienceDetail(id, cleanKeywords(keywords), Text.limit(content, TEXT_MAX, "활동 내용"), Text.limit(performance, TEXT_MAX, "성과"));
    }

    /** 저장소에서 읽은 행. 저장할 때 이미 검사를 통과했다 */
    public static ExperienceDetail restore(Long id, List<String> keywords, String content, String performance) {
        return new ExperienceDetail(Objects.requireNonNull(id), List.copyOf(keywords), content, performance);
    }

    void change(ExperienceDetail source) {
        this.keywords = source.keywords;
        this.content = source.content;
        this.performance = source.performance;
    }

    /** 앞뒤 공백을 지우고 빈 키워드와 중복은 뺀다. 순서는 받은 대로다 */
    private static List<String> cleanKeywords(List<String> keywords) {
        Set<String> cleaned = new LinkedHashSet<>();
        for (String keyword : keywords == null ? List.<String>of() : keywords) {
            String trimmed = keyword == null ? "" : keyword.strip();
            if (trimmed.length() > KEYWORD_MAX) {
                throw new InvalidExperienceException("키워드는 " + KEYWORD_MAX + "자까지 적을 수 있습니다.");
            }
            if (!trimmed.isEmpty()) {
                cleaned.add(trimmed);
            }
        }
        if (cleaned.size() > KEYWORDS_MAX) {
            throw new InvalidExperienceException("키워드는 " + KEYWORDS_MAX + "개까지 달 수 있습니다.");
        }
        return List.copyOf(cleaned);
    }

    public Long getId() {
        return id;
    }

    public List<String> getKeywords() {
        return keywords;
    }

    public String getContent() {
        return content;
    }

    public String getPerformance() {
        return performance;
    }
}
