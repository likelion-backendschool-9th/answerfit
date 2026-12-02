package com.likelion.answerfit.aitoken.adapter.out.ai;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public class HttpLlmStatus implements LlmStatusPort {

    private final String base;
    private final JsonMapper json;
    private final RestClient client;
    private final Supplier<String> activeProvider;
    private final Consumer<List<TaskUsage>> usageSink;

    /**
     * activeProvider는 관리자가 고른 제공자다. 매번 보내 AI 서버를 다시 켜도 다음 확인에서 선택이 돌아온다.
     * usageSink는 응답에 실린 사용량을 받는다. AI 서버는 한 번 돌려준 사용량을 다시 주지 않는다
     */
    public HttpLlmStatus(URI base, String token, JsonMapper json, Supplier<String> activeProvider,
            Consumer<List<TaskUsage>> usageSink) {
        this.activeProvider = activeProvider;
        this.usageSink = usageSink;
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
    public List<ProviderStatus> statuses() {
        JsonNode root;
        try {
            String response = client.post().uri(URI.create(base + "/internal/v1/llm-status"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsString(json.createObjectNode().put("requestId", UUID.randomUUID().toString())
                            .put("activeProvider", activeProvider.get())))
                    .retrieve().body(String.class);
            root = json.readTree(response);
        } catch (RestClientException | JacksonException failure) {
            throw new LlmStatusUnavailable();
        }
        List<TaskUsage> usage = new ArrayList<>();
        for (JsonNode item : root.path("usage")) {
            usage.add(new TaskUsage(item.path("provider").asString(), item.path("task").asString(),
                    item.path("requests").asLong(0), item.path("retried").asLong(0), item.path("failed").asLong(0),
                    item.path("inputTokens").asLong(0), item.path("outputTokens").asLong(0)));
        }
        if (!usage.isEmpty()) usageSink.accept(usage);
        String active = root.path("activeProvider").asString(null);
        List<ProviderStatus> statuses = new ArrayList<>();
        for (JsonNode item : root.path("providers")) {
            List<String> models = new ArrayList<>();
            item.path("models").forEach(model -> models.add(model.asString()));
            String provider = item.path("provider").asString();
            statuses.add(new ProviderStatus(provider, List.copyOf(models), item.path("outageId").asString(null),
                    item.path("keyConfigured").asBoolean(false), provider.equals(active)));
        }
        return statuses;
    }
}
