package com.likelion.answerfit.errorlog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.likelion.answerfit.errorlog.adapter.out.ai.HttpAiErrorLogs;
import com.likelion.answerfit.errorlog.application.port.out.AiErrorLogPort.AiErrorLogUnavailable;
import com.likelion.answerfit.errorlog.application.port.out.ErrorLogStore.Entry;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.json.JsonMapper;

class HttpAiErrorLogsTest {

    private static final String BODY = """
            {"requestId":"r","bootId":"boot-1","entries":[
             {"seq":4,"at":"2026-12-03T07:40:18.393589Z","level":"WARNING","logger":"app.clients.azure_speech",
              "message":"azure_speech_error status=401","exception":null},
             {"seq":5,"at":"2026-12-03T07:41:00Z","level":"CRITICAL","logger":"app.main","message":"m",
              "exception":"builtins.ValueError\\n  File x"},
             {"seq":6,"at":"읽을 수 없음","level":"ERROR","logger":"app.main","message":"버림","exception":null}]}""";

    @Test
    void 내부_토큰과_위치를_보내고_수준을_Spring과_같게_맞춘다() throws Exception {
        var token = new AtomicReference<String>();
        var sent = new AtomicReference<String>();
        var status = new AtomicInteger(200);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/v1/error-logs", exchange -> {
            token.set(exchange.getRequestHeaders().getFirst("X-Internal-Token"));
            sent.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = BODY.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status.get(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            var client = new HttpAiErrorLogs(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/"),
                    "secret", JsonMapper.builder().build());

            assertThat(client.after("boot-1", 3)).containsExactly(
                    new Entry(Instant.parse("2026-12-03T07:40:18.393589Z"), "AI", "WARN", "app.clients.azure_speech",
                            "azure_speech_error status=401", null, "boot-1", 4L),
                    new Entry(Instant.parse("2026-12-03T07:41:00Z"), "AI", "ERROR", "app.main", "m",
                            "builtins.ValueError\n  File x", "boot-1", 5L));
            assertThat(token.get()).isEqualTo("secret");
            assertThat(sent.get()).contains("\"bootId\":\"boot-1\"", "\"after\":3", "\"requestId\":");

            status.set(500);
            assertThatThrownBy(() -> client.after("boot-1", 3)).isInstanceOf(AiErrorLogUnavailable.class);
        } finally {
            server.stop(0);
        }
    }
}
