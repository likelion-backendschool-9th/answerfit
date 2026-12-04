package com.likelion.answerfit.interview.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;

import com.likelion.answerfit.interview.application.port.out.NewsSearch;
import com.likelion.answerfit.interview.application.port.out.NewsSearch.NewsItem;

class PtArticlePickerTest {

    private static final Instant NOW = Instant.parse("2026-12-04T00:00:00Z");
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final Map<String, List<NewsItem>> results = new HashMap<>();
    private final List<String> asked = new ArrayList<>();
    private final NewsSearch news = (query, count) -> {
        asked.add(query);
        return results.getOrDefault(query, List.of());
    };

    private static NewsItem item(String title, String press, long daysAgo) {
        return new NewsItem(title, "요약", press, "https://" + press + "/1", NOW.minus(daysAgo, ChronoUnit.DAYS));
    }

    @Test
    void 최근_7일_안에서_언론사와_제목이_겹치지_않는_3개를_고른다() throws Exception {
        results.put("AI", List.of(item("A", "a.com", 0), item("B", "a.com", 1), item("A", "b.com", 1),
                item("C", "c.com", 8), item("D", "d.com", 2), item("E", "e.com", 6)));

        List<NewsItem> picked = new PtArticlePicker(news, List.of("AI"), clock, new Random(1)).pick();

        assertThat(picked).hasSize(3).extracting(NewsItem::title).containsExactlyInAnyOrder("A", "D", "E");
    }

    @Test
    void 후보가_모자라면_다른_검색어로_한_번_더_찾는다() throws Exception {
        results.put("AI", List.of(item("A", "a.com", 0)));
        results.put("보안", List.of(item("B", "b.com", 0), item("C", "c.com", 0), item("D", "d.com", 0)));

        List<NewsItem> picked = new PtArticlePicker(news, List.of("AI", "보안"), clock, new Random(3)).pick();

        assertThat(picked).extracting(NewsItem::title).containsExactlyInAnyOrder("B", "C", "D");
    }

    @Test
    void 두_번_찾아도_모자라면_Unavailable() {
        results.put("AI", List.of(item("A", "a.com", 0)));

        assertThatThrownBy(() -> new PtArticlePicker(news, List.of("AI", "보안", "반도체"), clock, new Random(0)).pick())
                .isInstanceOf(NewsSearch.Unavailable.class);
        assertThat(asked).hasSize(2);
    }
}
