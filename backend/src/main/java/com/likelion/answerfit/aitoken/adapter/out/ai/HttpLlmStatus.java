package com.likelion.answerfit.aitoken.adapter.out.ai;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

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

    public HttpLlmStatus(URI base, String token, JsonMapper json) {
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
        try {
            String response = client.post().uri(URI.create(base + "/internal/v1/llm-status"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsString(json.createObjectNode().put("requestId", UUID.randomUUID().toString())))
                    .retrieve().body(String.class);
            List<ProviderStatus> statuses = new ArrayList<>();
            for (JsonNode item : json.readTree(response).path("providers")) {
                List<String> models = new ArrayList<>();
                item.path("models").forEach(model -> models.add(model.asString()));
                statuses.add(new ProviderStatus(item.path("provider").asString(), List.copyOf(models),
                        item.path("outageId").asString(null)));
            }
            return statuses;
        } catch (RestClientException | JacksonException failure) {
            throw new LlmStatusUnavailable();
        }
    }
}
