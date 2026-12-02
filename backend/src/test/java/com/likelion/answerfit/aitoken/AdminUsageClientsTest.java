package com.likelion.answerfit.aitoken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.likelion.answerfit.aitoken.adapter.out.ai.AnthropicAdminUsage;
import com.likelion.answerfit.aitoken.adapter.out.ai.OpenAiAdminUsage;
import com.likelion.answerfit.aitoken.application.port.out.ProviderUsagePort.TokenBucket;
import com.likelion.answerfit.aitoken.application.port.out.ProviderUsagePort.UsageUnavailable;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.json.JsonMapper;

class AdminUsageClientsTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Instant START = Instant.parse("2026-12-14T00:00:00Z");
    private static final Instant END = Instant.parse("2026-12-15T00:00:00Z");

    private final List<String> queries = new CopyOnWriteArrayList<>();
    private final Map<String, String> headers = new ConcurrentHashMap<>();
    private HttpServer server;

    private URI serve(Function<HttpExchange, String> reply) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            queries.add(exchange.getRequestURI().getPath() + "?" + exchange.getRequestURI().getRawQuery());
            exchange.getRequestHeaders().forEach((name, values) -> headers.put(name.toLowerCase(), values.getFirst()));
            String body = reply.apply(exchange);
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(body.startsWith("!") ? 500 : 200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    @AfterEach
    void stop() {
        if (server != null) server.stop(0);
    }

    @Test
    void Anthropic은_관리자_키로_쪽을_넘기며_토큰을_더하고_센트를_달러로_바꾼다() throws Exception {
        URI base = serve(exchange -> {
            String query = exchange.getRequestURI().getRawQuery();
            if (exchange.getRequestURI().getPath().endsWith("cost_report")) {
                return """
                        {"data":[{"starting_at":"2026-12-14T00:00:00Z","results":[{"amount":"123.45","currency":"USD"},
                        {"amount":"100","currency":"USD"}]}],"has_more":false,"next_page":null}""";
            }
            if (!query.contains("page=")) {
                return """
                        {"data":[{"starting_at":"2026-12-14T00:00:00Z","ending_at":"2026-12-14T01:00:00Z","results":[
                        {"uncached_input_tokens":5,"cache_read_input_tokens":2,"output_tokens":3,
                         "cache_creation":{"ephemeral_1h_input_tokens":1,"ephemeral_5m_input_tokens":1}},
                        {"uncached_input_tokens":10,"output_tokens":1}]}],"has_more":true,"next_page":"page_2"}""";
            }
            return """
                    {"data":[{"starting_at":"2026-12-14T01:00:00Z","results":[]}],"has_more":false,"next_page":null}""";
        });
        var usage = new AnthropicAdminUsage(base, "sk-ant-admin-test", JSON);

        assertThat(usage.tokens(START, END, true)).containsExactly(
                new TokenBucket(START, 19, 4), new TokenBucket(Instant.parse("2026-12-14T01:00:00Z"), 0, 0));
        assertThat(usage.costUsd(START, END)).isEqualByComparingTo("2.23");
        assertThat(headers).containsEntry("x-api-key", "sk-ant-admin-test").containsEntry("anthropic-version", "2023-06-01");
        assertThat(queries.getFirst()).isEqualTo("/v1/organizations/usage_report/messages?starting_at=2026-12-14T00:00:00Z"
                + "&ending_at=2026-12-15T00:00:00Z&bucket_width=1h&limit=168");
        assertThat(queries.get(1)).endsWith("&page=page_2");
    }

    @Test
    void OpenAI는_유닉스_초로_묻고_비용은_달러_그대로_더한다() throws Exception {
        URI base = serve(exchange -> exchange.getRequestURI().getPath().endsWith("costs") ? """
                {"object":"page","data":[{"object":"bucket","start_time":1797206400,"results":[
                {"amount":{"value":1.5,"currency":"usd"}},{"amount":{"value":0.255,"currency":"usd"}}]}],
                "has_more":false,"next_page":null}""" : """
                {"object":"page","data":[{"object":"bucket","start_time":1797206400,"end_time":1797292800,"results":[
                {"input_tokens":100,"output_tokens":20},{"input_tokens":5,"output_tokens":1}]}],
                "has_more":false,"next_page":null}""");
        var usage = new OpenAiAdminUsage(base, "admin-key", JSON);

        assertThat(usage.tokens(START, END, false)).containsExactly(new TokenBucket(START, 105, 21));
        assertThat(usage.costUsd(START, END)).isEqualByComparingTo("1.76");
        assertThat(headers).containsEntry("authorization", "Bearer admin-key");
        assertThat(queries.getFirst()).isEqualTo("/v1/organization/usage/completions?start_time=1797206400"
                + "&end_time=1797292800&bucket_width=1d&limit=31");
    }

    @Test
    void 제공자_오류는_키가_섞이지_않은_예외로_바꾼다() throws Exception {
        URI base = serve(exchange -> "!error sk-ant-admin-test");
        var usage = new AnthropicAdminUsage(base, "sk-ant-admin-test", JSON);
        assertThatThrownBy(() -> usage.costUsd(START, END)).isInstanceOf(UsageUnavailable.class)
                .message().doesNotContain("sk-ant");
        assertThat(new OpenAiAdminUsage(base, " ", JSON).connected()).isFalse();
    }
}
