package com.likelion.answerfit.errorlog.adapter.out.ai;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.likelion.answerfit.errorlog.application.port.out.AiErrorLogPort;
import com.likelion.answerfit.errorlog.application.port.out.ErrorLogStore.Entry;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** AI 서버의 POST /internal/v1/error-logs. 면접 진행과 같은 AI 서버 설정(answerfit.interview.ai.*)을 쓴다 */
public class HttpAiErrorLogs implements AiErrorLogPort {

    private final String base;
    private final JsonMapper json;
    private final RestClient client;

    public HttpAiErrorLogs(URI base, String token, JsonMapper json) {
        this.base = base.toString().replaceAll("/+$", "");
        this.json = json;
        var transport = java.net.http.HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
                .followRedirects(java.net.http.HttpClient.Redirect.NEVER).build();
        var factory = new JdkClientHttpRequestFactory(transport);
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.client = RestClient.builder().requestFactory(factory)
                .defaultHeaders(headers -> { if (!token.isBlank()) headers.set("X-Internal-Token", token); }).build();
    }

    @Override
    public List<Entry> after(String bootId, long after) {
        JsonNode root;
        try {
            String response = client.post().uri(URI.create(base + "/internal/v1/error-logs"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsString(json.createObjectNode().put("requestId", UUID.randomUUID().toString())
                            .put("bootId", bootId).put("after", after)))
                    .retrieve().body(String.class);
            root = json.readTree(response);
        } catch (RestClientException | JacksonException failure) {
            throw new AiErrorLogUnavailable();
        }
        String boot = root.path("bootId").asString("");
        List<Entry> entries = new ArrayList<>();
        for (JsonNode item : root.path("entries")) {
            try {
                entries.add(new Entry(Instant.parse(item.path("at").asString()), "AI", level(item.path("level").asString()),
                        item.path("logger").asString(""), item.path("message").asString(""),
                        item.path("exception").asString(null), boot, item.path("seq").asLong()));
            } catch (java.time.format.DateTimeParseException unreadable) {
                // 시각을 읽지 못한 한 줄 때문에 나머지를 버리지 않는다
            }
        }
        return entries;
    }

    /** Python의 WARNING·CRITICAL을 Spring과 같은 WARN·ERROR로 맞춘다 */
    static String level(String python) {
        return "WARNING".equals(python) ? "WARN" : "ERROR";
    }
}
