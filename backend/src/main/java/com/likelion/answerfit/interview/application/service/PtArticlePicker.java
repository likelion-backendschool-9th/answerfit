package com.likelion.answerfit.interview.application.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import com.likelion.answerfit.interview.application.port.out.NewsSearch;
import com.likelion.answerfit.interview.application.port.out.NewsSearch.NewsItem;

/** 검색어 하나를 무작위로 골라 최근 기사 중 언론사·제목이 겹치지 않는 후보를 무작위로 고른다. */
public final class PtArticlePicker {

    // properties 파일은 한글을 바로 쓰기 어려워 기본값을 코드에 둔다.
    public static final List<String> DEFAULT_QUERIES = List.of("AI 규제", "AI 저작권", "딥페이크", "개인정보 유출", "플랫폼 규제",
            "AI 일자리", "망 사용료", "데이터 주권", "사이버 보안 사고", "디지털 격차");
    static final int CANDIDATES = 3;
    private static final int FETCH = 50;
    private static final Duration RECENT = Duration.ofDays(7);

    private final NewsSearch news;
    private final List<String> queries;
    private final Clock clock;
    private final Random random;

    public PtArticlePicker(NewsSearch news, List<String> queries, Clock clock, Random random) {
        if (queries.isEmpty()) throw new IllegalArgumentException("PT 기사 검색어가 없다");
        this.news = news;
        this.queries = List.copyOf(queries);
        this.clock = clock;
        this.random = random;
    }

    /** 후보가 3개보다 적으면 다른 검색어로 한 번 더 찾고, 그래도 모자라면 Unavailable이다. */
    public List<NewsItem> pick() throws NewsSearch.Unavailable {
        List<String> order = new ArrayList<>(queries);
        Collections.shuffle(order, random);
        for (String query : order.subList(0, Math.min(2, order.size()))) {
            List<NewsItem> found = distinctRecent(news.search(query, FETCH));
            if (found.size() >= CANDIDATES) {
                Collections.shuffle(found, random);
                return List.copyOf(found.subList(0, CANDIDATES));
            }
        }
        throw new NewsSearch.Unavailable("PT 기사 후보가 모자라다");
    }

    private List<NewsItem> distinctRecent(List<NewsItem> items) {
        Instant since = clock.instant().minus(RECENT);
        Set<String> presses = new HashSet<>();
        Set<String> titles = new HashSet<>();
        List<NewsItem> out = new ArrayList<>();
        for (NewsItem item : items) {
            if (item.publishedAt().isBefore(since) || item.title().isBlank() || item.summary().isBlank()) continue;
            if (presses.contains(item.press()) || titles.contains(item.title())) continue;
            presses.add(item.press());
            titles.add(item.title());
            out.add(item);
        }
        return out;
    }
}
