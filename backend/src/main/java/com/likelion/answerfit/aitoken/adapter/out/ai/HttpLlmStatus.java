package com.likelion.answerfit.aitoken.adapter.out.ai;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import com.likelion.answerfit.aitoken.application.port.out.ActiveProviderPort.Selection;
import lombok.extern.slf4j.Slf4j;
import java.util.function.Supplier;

import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
public class HttpLlmStatus implements LlmStatusPort {

    private final String base;
    private final JsonMapper json;
    private final RestClient client;
    private final Supplier<Selection> activeProvider;
    private final BiConsumer<String, List<TaskUsage>> usageSink;

    /**
     * activeProvider는 관리자가 고른 제공자다. 매번 보내 AI 서버를 다시 켜도 다음 확인에서 선택이 돌아온다.
     * usageSink는 인스턴스 ID와 누적값을 받아 저장 완료한 차이만 기록한다. 조회 실패 시 다음 누적값으로 재시도한다
     */
    public HttpLlmStatus(URI base, String token, JsonMapper json, Supplier<Selection> activeProvider,
            BiConsumer<String, List<TaskUsage>> usageSink) {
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
            var selection = activeProvider.get();
            String response = client.post().uri(URI.create(base + "/internal/v1/llm-status"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsString(json.createObjectNode().put("requestId", UUID.randomUUID().toString())
                            .put("activeProvider", selection.provider()).put("providerVersion", selection.version())))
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
        String source = root.path("usageSource").asString(null);
        if (!usage.isEmpty() && source != null) {
            try {
                usageSink.accept(source, usage);
            } catch (RuntimeException failure) {
                // 누적값은 AI 서버에 남아 다음 폴링에서 다시 저장한다. 장애 상태는 별도로 전달한다.
                log.warn("AI 사용량 기록 실패. 다음 상태 조회에서 재시도함");
            }
        }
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
