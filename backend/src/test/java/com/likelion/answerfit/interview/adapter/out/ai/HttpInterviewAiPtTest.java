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
import com.likelion.answerfit.interview.application.port.out.InterviewAi.PtTask;
import com.likelion.answerfit.interview.entity.CompanyType;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.json.JsonMapper;

class HttpInterviewAiPtTest {

    private final AtomicReference<String> sent = new AtomicReference<>();
    private final AtomicReference<String> reply = new AtomicReference<>();
    private final AtomicReference<String> tasks = new AtomicReference<>();
    private static final String META = "\"presentationMeta\":{\"targetUnitIds\":[\"U1\"],\"targetCriteriaIds\":[\"U1-C1\"]}";
    private final HttpServer server = start();
    private final HttpInterviewAi ai = new HttpInterviewAi(URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
            "token", JsonMapper.builder().build());
    private final PtQuestionInput input = new PtQuestionInput("r1", CompanyType.PRIVATE, null, "클라우드 비용", "요약", "IT뉴스",
            "발표 글", "메모", 300, 2);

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
        assertThat(sent.get()).contains("\"companyType\":\"PRIVATE\"").doesNotContain("taskId");
        assertThat(generated.questions().getFirst().meta().has("probeId")).isFalse();
    }

    @Test
    void 공기업은_과제_ID와_발표_시간을_보내고_확인할_평가준거를_probeId로_남긴다() throws Exception {
        reply.set("""
                {"questions":[{"text":"지연은 어떻게 맞추나요?","targetUnitId":"U1","intent":"보완","targetCriterionId":"U1-C3"},
                 {"text":"한계는요?","targetUnitId":"U1","intent":"한계","targetCriterionId":null}],%s}
                """.formatted(META));
        var publicInput = new PtQuestionInput("r2", CompanyType.PUBLIC, "PT-ITO-03", "CDC 검토", "지시문", "정보기술운영",
                "발표 글", "메모", 300, 2);

        var generated = ai.generatePtQuestions(publicInput);

        assertThat(sent.get()).contains("\"companyType\":\"PUBLIC\"", "\"taskId\":\"PT-ITO-03\"",
                "\"presentationSeconds\":300");
        assertThat(generated.questions().get(0).meta().path("probeId").asString()).isEqualTo("U1-C3");
        assertThat(generated.questions().get(1).meta().has("probeId")).isFalse();
    }

    @Test
    void 공기업_과제_목록을_읽고_ID나_제목이_없는_과제는_뺀다() throws Exception {
        tasks.set("""
                {"requestId":"r3","tasks":[
                 {"taskId":"PT-ITO-03","track":"정보기술운영","title":"CDC 검토","instruction":"지시","background":"배경","artifact":"none"},
                 {"taskId":"","title":"빈 ID"},
                 {"taskId":"PT-ITD-04","track":"정보기술개발","title":"Stack","instruction":"지시","background":"","artifact":"code"}]}
                """);

        var found = ai.publicPtTasks("r3");

        assertThat(found).extracting(PtTask::taskId).containsExactly("PT-ITO-03", "PT-ITD-04");
        assertThat(found.get(1).artifact()).isEqualTo("code");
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
            created.createContext("/internal/v1/pt/tasks", exchange -> {
                exchange.getRequestBody().readAllBytes();
                byte[] body = tasks.get().getBytes(StandardCharsets.UTF_8);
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
