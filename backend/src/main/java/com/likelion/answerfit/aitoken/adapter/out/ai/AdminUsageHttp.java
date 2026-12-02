package com.likelion.answerfit.aitoken.adapter.out.ai;

import java.net.URI;
import java.time.Duration;
import java.util.function.Consumer;

import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.likelion.answerfit.aitoken.application.port.out.ProviderUsagePort.UsageUnavailable;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 제공자 Admin API를 GET으로 읽는다. 응답·예외 메시지에 키가 섞이지 않게 정해 둔 예외만 던진다 */
final class AdminUsageHttp {

    // 한 번 조회에서 넘길 쪽 수 상한. 구간과 limit을 맞춰 두어 보통 한 쪽이다.
    private static final int MAX_PAGES = 10;

    private final String base;
    private final JsonMapper json;
    private final RestClient client;

    AdminUsageHttp(URI base, JsonMapper json, Consumer<HttpHeaders> headers) {
        this.base = base.toString().replaceAll("/+$", "");
        this.json = json;
        var transport = java.net.http.HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
                .followRedirects(java.net.http.HttpClient.Redirect.NEVER).build();
        var factory = new JdkClientHttpRequestFactory(transport);
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.client = RestClient.builder().requestFactory(factory).defaultHeaders(headers)
                .defaultHeader(HttpHeaders.USER_AGENT, "answerfit-server").build();
    }

    /** next_page를 따라 모든 쪽의 data 버킷을 넘긴다 */
    void pages(String path, String query, Consumer<JsonNode> bucket) {
        String page = null;
        for (int count = 0; count < MAX_PAGES; count++) {
            String uri = base + path + "?" + query + (page == null ? "" : "&page=" + page);
            JsonNode body;
            try {
                body = json.readTree(client.get().uri(URI.create(uri)).retrieve().body(String.class));
            } catch (RestClientException | JacksonException | IllegalArgumentException failure) {
                throw new UsageUnavailable();
            }
            body.path("data").forEach(bucket);
            if (!body.path("has_more").asBoolean(false)) return;
            page = body.path("next_page").asString(null);
            if (page == null || !page.matches("[A-Za-z0-9_=-]{1,512}")) return;
        }
    }
}
