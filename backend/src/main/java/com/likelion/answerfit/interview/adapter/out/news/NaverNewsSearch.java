package com.likelion.answerfit.interview.adapter.out.news;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriComponentsBuilder;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.likelion.answerfit.interview.application.port.out.NewsSearch;

import lombok.extern.slf4j.Slf4j;

/**
 * 네이버 뉴스 검색(NAVER API HUB). https://api.ncloud-docs.com/docs/naver-api-hub-search-news
 * 네이버 개발자센터의 검색 API는 NAVER API HUB로 옮겨져 새 키는 Hub에서만 받는다. 개발자센터 키는 Hub에 쓸 수 없다.
 */
@Slf4j
public final class NaverNewsSearch implements NewsSearch {

    static final String URL = "https://naverapihub.apigw.ntruss.com/search/v1/news";

    private final RestClient client;
    private final boolean configured;

    public NaverNewsSearch(String clientId, String clientSecret) {
        this(timeoutClient(), clientId, clientSecret);
    }

    NaverNewsSearch(RestClient.Builder builder, String clientId, String clientSecret) {
        this.configured = !clientId.isBlank() && !clientSecret.isBlank();
        this.client = builder.defaultHeaders(headers -> {
            headers.set("X-NCP-APIGW-API-KEY-ID", clientId);
            headers.set("X-NCP-APIGW-API-KEY", clientSecret);
        }).build();
    }

    private static RestClient.Builder timeoutClient() {
        var transport = java.net.http.HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
                .followRedirects(java.net.http.HttpClient.Redirect.NEVER).build();
        var factory = new JdkClientHttpRequestFactory(transport);
        factory.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder().requestFactory(factory);
    }

    @Override
    public List<NewsItem> search(String query, int count) throws Unavailable {
        if (!configured) throw new Unavailable("네이버 검색 키가 없다");
        URI uri = UriComponentsBuilder.fromUriString(URL).queryParam("query", query).queryParam("display", count)
                .queryParam("sort", "date").encode().build().toUri();
        Body body;
        try {
            body = client.get().uri(uri).retrieve().body(Body.class);
        } catch (RestClientResponseException e) {
            log.warn("naver_news_error status={}", e.getStatusCode().value());
            throw new Unavailable("네이버 검색이 거절했다");
        } catch (RestClientException e) {
            log.warn("naver_news_unreachable type={}", e.getClass().getSimpleName());
            throw new Unavailable("네이버 검색에 닿지 못했다");
        }
        List<NewsItem> items = new ArrayList<>();
        if (body == null || body.items() == null) return items;
        for (Item item : body.items()) {
            NewsItem news = item.toNews();
            if (news != null) items.add(news);
        }
        return items;
    }

    record Body(List<Item> items) {}

    record Item(String title, @JsonProperty("originallink") String originalLink, String link, String description,
                String pubDate) {

        /** 원문 주소나 날짜를 읽지 못하면 버린다 */
        NewsItem toNews() {
            String url = originalLink == null || originalLink.isBlank() ? link : originalLink;
            try {
                URI uri = URI.create(url);
                if (uri.getHost() == null || !"https".equals(uri.getScheme()) && !"http".equals(uri.getScheme())) return null;
                Instant at = OffsetDateTime.parse(pubDate, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
                return new NewsItem(text(title), text(description), uri.getHost().replaceFirst("^www\\.", ""), url, at);
            } catch (IllegalArgumentException | NullPointerException | DateTimeParseException e) {
                return null;
            }
        }

        private static String text(String html) {
            return html == null ? "" : HtmlUtils.htmlUnescape(html.replaceAll("<[^>]*>", "")).strip();
        }
    }
}
