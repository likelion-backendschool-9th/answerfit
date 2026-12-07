package com.likelion.answerfit.evaluation.adapter.out.ai;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.likelion.answerfit.evaluation.application.port.out.EvaluationClient;
import com.likelion.answerfit.interview.entity.CompanyType;
import com.likelion.answerfit.interview.entity.InterviewType;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** 요청 형식은 ai-server/docs/api-examples를 따른다. */
public final class HttpEvaluationClient implements EvaluationClient {

    private final RestClient client;
    private final RestClient publicPt;
    private final String base;
    private final JsonMapper json;

    public HttpEvaluationClient(URI base, String token, JsonMapper json) {
        String scheme = base.getScheme();
        if (base.getHost() == null || base.getUserInfo() != null || base.getFragment() != null
                || (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme))) {
            throw new IllegalArgumentException("AI 서버 주소는 HTTP(S) URL이어야 합니다.");
        }
        this.base = base.toString().replaceAll("/+$", "");
        this.json = json;
        // AI 서버는 스레드 판정을 90초 안에 끝낸다.
        this.client = client(token, Duration.ofSeconds(100));
        // 공기업 PT는 발표와 질의응답 답변을 하나씩 판정해 240초까지 쓴다. 평가 작업 점유(300초)보다 짧다.
        this.publicPt = client(token, Duration.ofSeconds(250));
    }

    private static RestClient client(String token, Duration readTimeout) {
        var transport = java.net.http.HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .followRedirects(java.net.http.HttpClient.Redirect.NEVER).build();
        var factory = new JdkClientHttpRequestFactory(transport);
        factory.setReadTimeout(readTimeout);
        return RestClient.builder().requestFactory(factory)
                .defaultHeaders(headers -> { if (!token.isBlank()) headers.set("X-Internal-Token", token); }).build();
    }

    @Override
    public JsonNode evaluateThread(ThreadInput input) throws EvaluationFailure {
        ObjectNode body = json.createObjectNode().put("requestId", input.requestId())
                .put("companyType", input.companyType().name());
        ObjectNode thread = body.putObject("thread").put("mainQuestionId", input.mainQuestionId());
        String path = switch (input.type()) {
            case CS -> {
                var bank = input.bank();
                thread.put("text", input.turns().getFirst().text()).put("category", bank.category())
                        .put("modelAnswer", bank.modelAnswer());
                bank.keywords().forEach(thread.putArray("keywords")::add);
                yield "/cs/thread-feedbacks";
            }
            case EXPERIENCE -> {
                body.put("hasJobDescription", input.hasJobDescription());
                yield "/experience/thread-evaluations";
            }
            case PERSONALITY -> {
                input.coreValues().forEach(body.putArray("coreValues")::add);
                yield "/personality/thread-evaluations";
            }
            case PT -> {
                var pt = input.pt();
                body.put("memo", pt.memo()).put("presentationSeconds", pt.presentationSeconds())
                        .putObject("article").put("title", pt.title()).put("summary", pt.summary()).put("press", pt.press());
                if (pt.taskId() != null) body.put("taskId", pt.taskId());
                yield "/pt/thread-evaluations";
            }
        };
        if (input.type() != InterviewType.CS) {
            thread.put("intent", input.intent() == null ? "" : input.intent())
                    .set("rubricMeta", input.turns().getFirst().meta().get("rubricMeta"));
        }
        ArrayNode turns = thread.putArray("turns");
        for (var turn : input.turns()) {
            ObjectNode item = turns.addObject().put("questionId", turn.questionId())
                    .put("kind", turn.main() ? "MAIN" : "FOLLOW_UP").put("text", turn.text())
                    .put("answerText", turn.answerText())
                    // 턴 점검이 시간 초과로 끝나 사전 검사 결과가 없으면 VALID로 보낸다(API 예시 문서).
                    .put("precheck", turn.precheck() == null ? "VALID" : turn.precheck());
            var keys = input.type() == InterviewType.CS
                    ? new String[] {"followUpType", "judgment", "similarity"} : new String[] {"probeId"};
            for (String key : keys) item.set(key, turn.meta().get(key));
        }
        boolean publicPtTask = input.type() == InterviewType.PT && input.pt().taskId() != null;
        return post(publicPtTask ? publicPt : client, path, body);
    }

    @Override
    public JsonNode judgeExperienceFit(ThreadInput input) throws EvaluationFailure {
        ObjectNode body = json.createObjectNode().put("requestId", input.requestId())
                .put("companyType", input.companyType().name());
        ObjectNode thread = body.putObject("thread").put("mainQuestionId", input.mainQuestionId())
                .put("intent", input.intent() == null ? "" : input.intent());
        thread.set("rubricMeta", input.turns().getFirst().meta().get("rubricMeta"));
        ArrayNode turns = thread.putArray("turns");
        for (var turn : input.turns()) {
            turns.addObject().put("questionId", turn.questionId()).put("kind", turn.main() ? "MAIN" : "FOLLOW_UP")
                    .put("text", turn.text()).put("answerText", turn.answerText())
                    .put("precheck", turn.precheck() == null ? "VALID" : turn.precheck());
        }
        ArrayNode experiences = body.putArray("experiences");
        for (var experience : input.experiences()) {
            ObjectNode node = experiences.addObject().put("experienceId", experience.experienceId())
                    .put("title", experience.title()).put("activityType", experience.activityType())
                    .put("organizationName", experience.organization()).put("myPosition", experience.role());
            ArrayNode details = node.putArray("details");
            experience.details().forEach(detail -> {
                ObjectNode item = details.addObject().put("content", detail.content())
                        .put("performance", detail.performance());
                detail.keywords().forEach(item.putArray("keyword")::add);
            });
        }
        return post("/experience/experience-fits", body);
    }

    @Override
    public CsJudgment judgeCsTurn(String requestId, CompanyType companyType, Bank bank, List<Turn> turns)
            throws EvaluationFailure {
        Turn main = turns.getFirst();
        List<Turn> followUps = turns.subList(1, turns.size());
        ObjectNode body = json.createObjectNode().put("requestId", requestId).put("companyType", companyType.name())
                .put("followUpCount", followUps.size()).put("sttRetryCount", 0)
                .put("supplementUsed", followUps.stream()
                        .anyMatch(turn -> "SUPPLEMENT".equals(turn.meta().path("followUpType").asString(null))));
        ObjectNode question = body.putObject("mainQuestion").put("questionId", main.questionId())
                .put("text", main.text()).put("category", bank.category()).put("modelAnswer", bank.modelAnswer());
        bank.keywords().forEach(question.putArray("keywords")::add);
        csTurn(body.putObject("currentTurn"), turns.getLast());
        ArrayNode previous = body.putArray("previousTurns");
        turns.subList(0, turns.size() - 1).forEach(turn -> csTurn(previous.addObject(), turn));
        JsonNode response = post("/cs/turn-evaluations", body);
        JsonNode judgment = response.get("judgment");
        return new CsJudgment(response.path("precheck").asString(null),
                judgment == null || judgment.isNull() ? null : judgment, response.path("similarity").get("value"));
    }

    private static void csTurn(ObjectNode node, Turn turn) {
        node.put("questionId", turn.questionId()).put("kind", turn.main() ? "MAIN" : "FOLLOW_UP")
                .put("text", turn.text()).put("answerText", turn.answerText() == null ? "" : turn.answerText());
    }

    @Override
    public JsonNode scoreSection(SectionInput input) throws EvaluationFailure {
        ObjectNode body = json.createObjectNode().put("requestId", input.requestId())
                .put("companyType", input.companyType().name()).put("interviewType", input.type().name())
                .put("rubricVersion", input.rubricVersion());
        ArrayNode threads = body.putArray("threads");
        for (JsonNode result : input.threads()) {
            JsonNode scores = result.get("scores");
            ObjectNode thread = threads.addObject().put("mainQuestionId", result.get("mainQuestionId").asLong())
                    .put("status", result.get("status").asString());
            thread.set("zeroReason", scores.get("zeroReason"));
            ArrayNode units = thread.putArray("units");
            scores.get("units").forEach(unit -> units.addObject().put("unitId", unit.get("unitId").asString())
                    .set("points", unit.get("points")));
            thread.set("basicScore", scores.get("basicScore"));
            thread.set("totalScore", scores.get("totalScore"));
        }
        return post("/section-scores", body);
    }

    private JsonNode post(String path, ObjectNode body) throws EvaluationFailure {
        return post(client, path, body);
    }

    private JsonNode post(RestClient client, String path, ObjectNode body) throws EvaluationFailure {
        try {
            String response = client.post().uri(URI.create(base + "/internal/v1" + path))
                    .contentType(MediaType.APPLICATION_JSON).body(json.writeValueAsString(body))
                    .retrieve().body(String.class);
            return json.readTree(response);
        } catch (RestClientResponseException failure) {
            int status = failure.getStatusCode().value();
            // 응답 본문에 답변 원문이 섞일 수 있어 상태 코드만 남긴다.
            throw new EvaluationFailure(status == 408 || status == 429 || status >= 500, "AI 서버 응답 " + status);
        } catch (RestClientException failure) {
            throw new EvaluationFailure(failure.contains(IOException.class), "AI 서버에 연결하지 못했어요.");
        } catch (JacksonException failure) {
            throw new EvaluationFailure(false, "AI 서버 응답 형식이 올바르지 않아요.");
        }
    }
}
