package com.likelion.answerfit.evaluation.adapter.out.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.likelion.answerfit.evaluation.application.port.out.EvaluationClient.PtContext;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationClient.ThreadInput;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationClient.Turn;
import com.likelion.answerfit.interview.entity.CompanyType;
import com.likelion.answerfit.interview.entity.InterviewType;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class HttpEvaluationClientPtTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final AtomicReference<String> sent = new AtomicReference<>();
    private final HttpServer server = start();

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void PT는_발표_목표와_기사_메모를_함께_보낸다() throws Exception {
        var client = new HttpEvaluationClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort()), "token", JSON);
        JsonNode meta = JSON.readTree("{\"rubricMeta\":{\"targetUnitIds\":[\"U1\"],\"targetCriteriaIds\":[\"U1-C1\"]}}");
        var turns = List.of(new Turn(1, true, "발표해 주세요.", "발표", null, meta),
                new Turn(2, false, "왜요?", "비용 때문입니다", null, JSON.createObjectNode()));
        var input = new ThreadInput("r1", InterviewType.PT, CompanyType.PRIVATE, 1, "PT_PRESENTATION", turns, null,
                false, List.of(), List.of(), new PtContext("클라우드 비용", "요약", "IT뉴스", "메모", null, 300));

        client.evaluateThread(input);

        JsonNode body = JSON.readTree(sent.get());
        assertThat(body.at("/article/press").asString()).isEqualTo("IT뉴스");
        assertThat(body.path("memo").asString()).isEqualTo("메모");
        assertThat(body.at("/thread/rubricMeta/targetCriteriaIds/0").asString()).isEqualTo("U1-C1");
        assertThat(body.at("/thread/turns/1/kind").asString()).isEqualTo("FOLLOW_UP");
        assertThat(body.at("/thread/turns/1/precheck").asString()).isEqualTo("VALID");
    }

    @Test
    void 공기업_PT는_과제_ID와_발표_시간을_보내고_질의응답이_확인할_준거를_probeId로_보낸다() throws Exception {
        var client = new HttpEvaluationClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort()), "token", JSON);
        JsonNode meta = JSON.readTree("{\"rubricMeta\":{\"targetUnitIds\":[\"U1\"],\"targetCriteriaIds\":[\"U1-C1\"]}}");
        JsonNode probe = JSON.readTree("{\"rubricMeta\":{\"targetUnitIds\":[\"U1\"]},\"probeId\":\"U1-C1\"}");
        var turns = List.of(new Turn(1, true, "발표해 주세요.", "발표", null, meta),
                new Turn(2, false, "지연은요?", "로그를 읽습니다", null, probe));
        var input = new ThreadInput("r2", InterviewType.PT, CompanyType.PUBLIC, 1, "PT_PRESENTATION", turns, null,
                false, List.of(), List.of(), new PtContext("CDC 검토", "지시문", "정보기술운영", "메모", "PT-ITO-03", 280));

        client.evaluateThread(input);

        JsonNode body = JSON.readTree(sent.get());
        assertThat(body.path("companyType").asString()).isEqualTo("PUBLIC");
        assertThat(body.path("taskId").asString()).isEqualTo("PT-ITO-03");
        assertThat(body.path("presentationSeconds").asInt()).isEqualTo(280);
        assertThat(body.at("/thread/turns/1/probeId").asString()).isEqualTo("U1-C1");
    }

    private HttpServer start() {
        try {
            HttpServer created = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            created.createContext("/internal/v1/pt/thread-evaluations", exchange -> {
                sent.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            created.start();
            return created;
        } catch (java.io.IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
