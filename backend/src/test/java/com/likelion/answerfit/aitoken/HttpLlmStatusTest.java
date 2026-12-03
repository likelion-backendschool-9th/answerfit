package com.likelion.answerfit.aitoken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.likelion.answerfit.aitoken.adapter.out.ai.HttpLlmStatus;
import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort.LlmStatusUnavailable;
import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort.ProviderStatus;
import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort.TaskUsage;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.json.JsonMapper;

class HttpLlmStatusTest {

    private static final String BODY = """
            {"usageSource":"source-1","requestId":"r","activeProvider":"openai","providers":[
             {"provider":"openai","models":["gpt-model"],"keyConfigured":true,"quotaExhausted":false,"outageId":null,"outageSince":null},
             {"provider":"anthropic","models":["claude-a","claude-b"],"keyConfigured":false,"quotaExhausted":true,"outageId":"abc",
              "outageSince":"2026-12-02T00:00:00Z"}],
             "usage":[{"provider":"openai","task":"turn_check","requests":3,"retried":1,"failed":0,
              "inputTokens":300,"outputTokens":40}]}""";

    @Test
    void 내부_토큰과_고른_제공자를_보내고_제공자별_모델_키_장애를_읽는다() throws Exception {
        var token = new AtomicReference<String>();
        var sent = new AtomicReference<String>();
        List<TaskUsage> saved = new ArrayList<>();
        var status = new AtomicInteger(200);
        var rejectUsage = new java.util.concurrent.atomic.AtomicBoolean(false);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/v1/llm-status", exchange -> {
            token.set(exchange.getRequestHeaders().getFirst("X-Internal-Token"));
            sent.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = BODY.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status.get(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            var client = new HttpLlmStatus(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/"), "secret",
                    JsonMapper.builder().build(), () -> new com.likelion.answerfit.aitoken.application.port.out.ActiveProviderPort.Selection("openai", 7),
                    (source, usage) -> {
                        if (rejectUsage.get()) throw new IllegalStateException("temporary DB error");
                        saved.addAll(usage);
                    });
            assertThat(client.statuses()).containsExactly(
                    new ProviderStatus("openai", List.of("gpt-model"), null, true, true),
                    new ProviderStatus("anthropic", List.of("claude-a", "claude-b"), "abc", false, false));
            assertThat(token.get()).isEqualTo("secret");
            assertThat(sent.get()).contains("\"activeProvider\":\"openai\"");
            assertThat(sent.get()).contains("\"providerVersion\":7");
            assertThat(saved).containsExactly(new TaskUsage("openai", "turn_check", 3, 1, 0, 300, 40));

            rejectUsage.set(true);
            assertThat(client.statuses()).anyMatch(item -> "abc".equals(item.outageId()));
            rejectUsage.set(false);
            client.statuses();
            assertThat(saved).hasSize(2);
            status.set(500);
            assertThatThrownBy(client::statuses).isInstanceOf(LlmStatusUnavailable.class);
        } finally {
            server.stop(0);
        }
    }
}
