package com.likelion.answerfit.interview.adapter.out.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.likelion.answerfit.interview.application.port.out.InterviewAi.AiFailure;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.GeneratedQuestion;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.PtQuestionInput;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.json.JsonMapper;

class HttpInterviewAiPtTest {

    private final AtomicReference<String> sent = new AtomicReference<>();
    private final AtomicReference<String> reply = new AtomicReference<>();
    private static final String META = "\"presentationMeta\":{\"targetUnitIds\":[\"U1\"],\"targetCriteriaIds\":[\"U1-C1\"]}";
    private final HttpServer server = start();
    private final HttpInterviewAi ai = new HttpInterviewAi(URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
            "token", JsonMapper.builder().build());
    private final PtQuestionInput input = new PtQuestionInput("r1", "클라우드 비용", "요약", "IT뉴스", "발표 글", "메모", 2);

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void 기사_발표_메모를_보내고_빈_질문은_버리며_질문_수까지만_받는다() throws Exception {
        reply.set("""
                {"questions":[{"text":"왜 골랐나요?","targetUnitId":"U2","intent":"선택 근거"},{"text":" "},
                 {"text":"비용은?","targetUnitId":"U3"},{"text":"세 번째","targetUnitId":"U4"}],%s}
                """.formatted(META));

        var generated = ai.generatePtQuestions(input);

        assertThat(sent.get()).contains("\"title\":\"클라우드 비용\"", "\"press\":\"IT뉴스\"",
                "\"presentation\":\"발표 글\"", "\"memo\":\"메모\"", "\"questionCount\":2");
        assertThat(generated.questions()).extracting(GeneratedQuestion::text).containsExactly("왜 골랐나요?", "비용은?");
        assertThat(generated.questions().getFirst().meta().at("/rubricMeta/targetUnitIds/0").asString()).isEqualTo("U2");
        assertThat(generated.presentationMeta().at("/rubricMeta/targetCriteriaIds/0").asString()).isEqualTo("U1-C1");
    }

    @Test
    void 발표_목표가_없으면_실패다() {
        reply.set("{\"questions\":[{\"text\":\"왜 골랐나요?\",\"targetUnitId\":\"U2\"}]}");

        assertThatThrownBy(() -> ai.generatePtQuestions(input)).isInstanceOf(AiFailure.class);
    }

    @Test
    void 질문이_하나도_없으면_실패다() {
        reply.set("{\"questions\":[]," + META + "}");

        assertThatThrownBy(() -> ai.generatePtQuestions(input)).isInstanceOf(AiFailure.class);
    }

    private HttpServer start() {
        try {
            HttpServer created = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            created.createContext("/internal/v1/pt/question-sets", exchange -> {
                sent.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                byte[] body = reply.get().getBytes(StandardCharsets.UTF_8);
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
