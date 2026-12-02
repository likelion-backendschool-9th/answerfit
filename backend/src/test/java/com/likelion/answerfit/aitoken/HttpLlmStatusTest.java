package com.likelion.answerfit.aitoken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.likelion.answerfit.aitoken.adapter.out.ai.HttpLlmStatus;
import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort.LlmStatusUnavailable;
import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort.ProviderStatus;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.json.JsonMapper;

class HttpLlmStatusTest {

    private static final String BODY = """
            {"requestId":"r","providers":[
             {"provider":"openai","models":["gpt-model"],"quotaExhausted":false,"outageId":null,"outageSince":null},
             {"provider":"anthropic","models":["claude-a","claude-b"],"quotaExhausted":true,"outageId":"abc",
              "outageSince":"2026-12-02T00:00:00Z"}]}""";

    @Test
    void 내부_토큰을_보내고_제공자별_모델과_장애를_읽는다() throws Exception {
        var token = new AtomicReference<String>();
        var status = new AtomicInteger(200);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/v1/llm-status", exchange -> {
            token.set(exchange.getRequestHeaders().getFirst("X-Internal-Token"));
            exchange.getRequestBody().readAllBytes();
            byte[] body = BODY.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status.get(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            var client = new HttpLlmStatus(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/"), "secret",
                    JsonMapper.builder().build());
            assertThat(client.statuses()).containsExactly(
                    new ProviderStatus("openai", List.of("gpt-model"), null),
                    new ProviderStatus("anthropic", List.of("claude-a", "claude-b"), "abc"));
            assertThat(token.get()).isEqualTo("secret");

            status.set(500);
            assertThatThrownBy(client::statuses).isInstanceOf(LlmStatusUnavailable.class);
        } finally {
            server.stop(0);
        }
    }
}
