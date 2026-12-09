package com.likelion.answerfit.interview.adapter.out.ai;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import com.likelion.answerfit.interview.entity.SpeechRate;
import com.likelion.answerfit.interview.application.port.out.InterviewAi;
import com.likelion.answerfit.interview.entity.InterviewType;
import com.likelion.answerfit.interview.entity.QuestionSpeech;

import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

@Slf4j
public final class HttpInterviewAi implements InterviewAi {

    // AI 서버 personality/probe_policy.py의 가정형 꼬리질문 ID
    private static final String SITUATIONAL_PROBE = "SITUATIONAL";
    private static final int MAX_HINTS = 100;
    private static final int MAX_HINT_LENGTH = 50;

    private final String base;
    private final JsonMapper json;
    /** AI 서버에 STT 제공자 키가 없거나 키가 거절됐을 때의 오류 코드 */
    private static final String NOT_CONFIGURED = "SPEECH_NOT_CONFIGURED";
    // AI 서버는 질문 생성을 60초, 턴 점검을 8초 안에 끝낸다.
    private final RestClient generation;
    // 공기업 PT 질문은 발표 판정과 질문 생성 두 번을 차례로 부른다.
    private final RestClient twoStepGeneration;
    private final RestClient turns;
    // STT는 10초 안에 끝나고, 녹음 파일(최대 25MB) 전송 시간을 더한다.
    private final RestClient speech;

    public HttpInterviewAi(URI base, String token, JsonMapper json) {
        String scheme = base.getScheme();
        if (base.getHost() == null || base.getUserInfo() != null || base.getFragment() != null
                || (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme))) {
            throw new IllegalArgumentException("AI 서버 주소는 HTTP(S) URL이어야 합니다.");
        }
        this.base = base.toString().replaceAll("/+$", "");
        this.json = json;
        this.generation = client(token, Duration.ofSeconds(65));
        this.twoStepGeneration = client(token, Duration.ofSeconds(130));
        this.turns = client(token, Duration.ofSeconds(12));
        this.speech = client(token, Duration.ofSeconds(30));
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
    public List<GeneratedQuestion> generateExperienceQuestions(QuestionSetInput input) throws AiFailure {
        ObjectNode body = json.createObjectNode().put("requestId", input.requestId())
                .put("companyType", input.companyType().name()).put("questionCount", input.questionCount());
        ArrayNode documents = body.putArray("documents");
        input.documents().forEach(document -> documents.addObject().put("documentId", document.documentId())
                .put("docType", document.docType()).put("text", document.text()));
        ArrayNode competencies = body.putArray("competencies");
        input.competencies().forEach(competency -> competencies.addObject()
                .put("competencyId", competency.competencyId()).put("name", competency.name())
                .put("description", competency.description()).put("evidence", competency.evidence()));
        ArrayNode experiences = body.putArray("experiences");
        input.experiences().forEach(experience -> {
            ObjectNode node = experiences.addObject().put("experienceId", experience.experienceId())
                    .put("title", experience.title()).put("activityType", experience.activityType())
                    .put("organizationName", experience.organization()).put("myPosition", experience.role());
            ArrayNode details = node.putArray("details");
            experience.details().forEach(detail -> {
                ObjectNode item = details.addObject().put("content", detail.content())
                        .put("performance", detail.performance());
                detail.keywords().forEach(item.putArray("keyword")::add);
            });
        });
        JsonNode response = post(generation, "/experience/question-sets", body, "면접 질문을 만들지 못했어요. 잠시 뒤 다시 시도해 주세요.");
        List<GeneratedQuestion> questions = new ArrayList<>();
        for (JsonNode question : response.path("questions")) {
            ObjectNode meta = json.createObjectNode();
            meta.putObject("rubricMeta").set("targetUnitIds", question.path("targetUnitIds"));
            ((ObjectNode) meta.get("rubricMeta")).set("targetCriteriaIds", question.path("targetCriteriaIds"));
            JsonNode competency = question.path("competencyId");
            questions.add(new GeneratedQuestion(question.path("text").asString(), question.path("intent").asString(null),
                    question.path("hint").asString(null), competency.isNumber() ? competency.asLong() : null, meta));
        }
        if (questions.isEmpty()) throw new AiFailure("면접 질문을 만들지 못했어요. 서류 내용을 확인해 주세요.");
        return questions;
    }

    @Override
    public PtQuestions generatePtQuestions(PtQuestionInput input) throws AiFailure {
        ObjectNode body = json.createObjectNode().put("requestId", input.requestId())
                .put("companyType", input.companyType().name())
                .put("presentation", input.presentation()).put("memo", input.memo())
                .put("questionCount", input.questionCount()).put("presentationSeconds", input.presentationSeconds());
        if (input.taskId() != null) body.put("taskId", input.taskId());
        body.putObject("article").put("title", input.articleTitle()).put("summary", input.articleSummary())
                .put("press", input.articlePress());
        RestClient client = input.taskId() == null ? generation : twoStepGeneration;
        JsonNode response = post(client, "/pt/question-sets", body, "발표 질문을 만들지 못했어요. 잠시 뒤 다시 시도해 주세요.");
        JsonNode target = response.path("presentationMeta");
        if (target.path("targetUnitIds").isEmpty() || target.path("targetCriteriaIds").isEmpty()) {
            throw new AiFailure("발표 질문을 만들지 못했어요. 잠시 뒤 다시 시도해 주세요.");
        }
        ObjectNode presentationMeta = json.createObjectNode();
        presentationMeta.set("rubricMeta", target);
        List<GeneratedQuestion> questions = new ArrayList<>();
        for (JsonNode question : response.path("questions")) {
            String text = question.path("text").asString("").strip();
            if (text.isEmpty() || text.length() > 500) continue;
            ObjectNode meta = json.createObjectNode();
            meta.putObject("rubricMeta").putArray("targetUnitIds").add(question.path("targetUnitId").asString(""));
            String criterion = question.path("targetCriterionId").asString(null);
            if (criterion != null && !criterion.isBlank()) meta.put("probeId", criterion);
            questions.add(new GeneratedQuestion(text, question.path("intent").asString(null), null, null, meta));
        }
        if (questions.isEmpty()) throw new AiFailure("발표 질문을 만들지 못했어요. 잠시 뒤 다시 시도해 주세요.");
        return new PtQuestions(
                questions.size() > input.questionCount() ? questions.subList(0, input.questionCount()) : questions,
                presentationMeta);
    }

    @Override
    public List<PlannedQuestion> planPersonalityQuestions(PersonalitySetInput input) throws AiFailure {
        ObjectNode body = json.createObjectNode().put("requestId", input.requestId())
                .put("companyType", input.companyType().name()).put("questionCount", input.questionCount());
        ArrayNode candidates = body.putArray("bankCandidates");
        input.candidates().forEach(candidate -> candidates.addObject().put("bankQuestionId", candidate.bankQuestionId())
                .put("unitId", candidate.unitId()).put("text", candidate.text()).put("hint", candidate.hint()));
        ArrayNode coreValues = body.putArray("coreValues");
        input.coreValues().forEach(value -> {
            ObjectNode item = coreValues.addObject().put("name", value.name());
            if (value.id() != null) item.put("coreValueId", value.id());
        });
        input.excludedBankQuestionIds().forEach(body.putArray("excludedBankQuestionIds")::add);
        JsonNode response = post(turns, "/personality/question-sets", body, "인성 면접 질문을 고르지 못했어요. 잠시 뒤 다시 시도해 주세요.");
        // 보낸 후보만 받고 문장·힌트는 DB 값을 쓴다. AI가 고친 문장이나 모르는 ID는 저장하지 않는다.
        Map<Long, BankCandidate> sent = new HashMap<>();
        input.candidates().forEach(candidate -> sent.put(candidate.bankQuestionId(), candidate));
        List<CoreValue> values = new ArrayList<>(input.coreValues());
        List<PlannedQuestion> questions = new ArrayList<>();
        for (JsonNode question : response.path("questions")) {
            ObjectNode meta = json.createObjectNode();
            ObjectNode rubric = meta.putObject("rubricMeta");
            rubric.set("targetUnitIds", question.path("targetUnitIds"));
            rubric.set("targetCriteriaIds", question.path("targetCriteriaIds"));
            String intent = question.path("intent").asString(null);
            if ("GENERATED".equals(question.path("source").asString())) {
                // 가치 질문은 AI 서버가 정해 둔 틀에 값 이름을 넣어 만든다. 보낸 값마다 한 번만 받는다.
                Long valueId = question.path("coreValueId").isNumber() ? question.path("coreValueId").asLong() : null;
                String text = question.path("text").asString("").strip();
                if (text.isEmpty() || text.length() > 500) continue;
                CoreValue value = values.stream().filter(item -> Objects.equals(item.id(), valueId)
                        && text.contains(item.name())).findFirst().orElse(null);
                if (value == null) continue;
                values.remove(value);
                questions.add(new PlannedQuestion(null, text, null, intent, meta));
                continue;
            }
            if (!question.path("bankQuestionId").isNumber()) continue;
            BankCandidate candidate = sent.remove(question.path("bankQuestionId").asLong());
            if (candidate == null) continue;
            questions.add(new PlannedQuestion(candidate.bankQuestionId(), candidate.text(), candidate.hint(), intent, meta));
        }
        // 후보가 요청 개수 이상일 때만 부르므로, 모자라면 AI 응답이 잘못된 것이다.
        if (questions.size() < input.questionCount()) throw new AiFailure("인성 면접 질문을 고르지 못했어요.");
        return questions.subList(0, input.questionCount());
    }

    @Override
    public TurnOutcome checkTurn(TurnInput input) throws AiFailure {
        boolean cs = input.type() == InterviewType.CS;
        ObjectNode body = json.createObjectNode().put("requestId", input.requestId())
                .put("companyType", input.companyType().name()).put("followUpCount", input.followUpMetas().size())
                .put("sttRetryCount", 0);
        ObjectNode main = body.putObject("mainQuestion").put("questionId", input.main().questionId());
        if (cs) {
            main.put("text", input.main().text()).put("category", input.bank().category())
                    .put("modelAnswer", input.bank().modelAnswer());
            input.bank().keywords().forEach(main.putArray("keywords")::add);
            var embedding = input.bank().embedding();
            if (embedding != null) {
                ArrayNode vector = main.putObject("modelAnswerEmbedding").put("model", embedding.model()).putArray("vector");
                for (float value : embedding.vector()) vector.add(value);
            }
            body.put("supplementUsed", input.followUpMetas().stream()
                    .anyMatch(meta -> "SUPPLEMENT".equals(meta.path("followUpType").asString(null))));
        } else {
            main.set("rubricMeta", input.mainMeta().get("rubricMeta"));
            ArrayNode asked = body.putArray("askedProbeIds");
            input.followUpMetas().forEach(meta -> { if (meta.hasNonNull("probeId")) asked.add(meta.get("probeId").asString()); });
            // 경험이 없다고 해 가정형 질문을 낸 뒤의 답은 가정형 기준으로 본다.
            if (input.type() == InterviewType.PERSONALITY) body.put("situationalMode", input.followUpMetas().stream()
                    .anyMatch(meta -> SITUATIONAL_PROBE.equals(meta.path("probeId").asString(null))));
        }
        turn(body.putObject("currentTurn"), input.current());
        ArrayNode previous = body.putArray("previousTurns");
        input.previous().forEach(turn -> turn(previous.addObject(), turn));

        String path = switch (input.type()) {
            case CS -> "/cs/turn-evaluations";
            case PERSONALITY -> "/personality/turn-checks";
            default -> "/experience/turn-checks";
        };
        JsonNode response = post(turns, path, body, "답변을 점검하지 못했어요.");
        ObjectNode currentMeta = json.createObjectNode();
        if (cs) {
            currentMeta.set("judgment", response.get("judgment"));
            currentMeta.set("similarity", response.path("similarity").get("value"));
        }
        JsonNode followUp = response.path("followUp");
        FollowUp next = null;
        if ("FOLLOW_UP".equals(response.path("recommendedAction").asString(null)) && followUp.isObject()) {
            ObjectNode meta = json.createObjectNode();
            if (cs) meta.set("followUpType", followUp.get("type"));
            else meta.set("probeId", followUp.get("probeId"));
            next = new FollowUp(followUp.path("text").asString(), followUp.path("intent").asString(null), meta);
        }
        return new TurnOutcome(response.path("precheck").asString(null), currentMeta, next);
    }

    @Override
    public List<PtTask> publicPtTasks(String requestId) throws AiFailure {
        ObjectNode body = json.createObjectNode().put("requestId", requestId);
        JsonNode response = post(turns, "/pt/tasks", body, "PT 발표 과제를 불러오지 못했어요.");
        List<PtTask> tasks = new ArrayList<>();
        for (JsonNode task : response.path("tasks")) {
            String id = task.path("taskId").asString("");
            String title = task.path("title").asString("");
            if (id.isBlank() || title.isBlank()) continue;
            tasks.add(new PtTask(id, task.path("track").asString(""), title, task.path("instruction").asString(""),
                    task.path("background").asString(""), task.path("artifact").asString("none")));
        }
        return tasks;
    }

    @Override
    public Embeddings embedModelAnswers(String requestId, List<String> texts) throws AiFailure {
        ObjectNode body = json.createObjectNode().put("requestId", requestId).put("purpose", "MODEL_ANSWER");
        texts.forEach(body.putArray("texts")::add);
        JsonNode response = post(turns, "/embeddings", body, "모범답안을 임베딩하지 못했어요.");
        List<float[]> vectors = new ArrayList<>();
        for (JsonNode node : response.path("vectors")) {
            float[] vector = new float[node.size()];
            for (int index = 0; index < vector.length; index++) vector[index] = node.get(index).floatValue();
            vectors.add(vector);
        }
        String model = response.path("model").asString("");
        if (model.isBlank() || vectors.size() != texts.size() || vectors.stream().anyMatch(vector -> vector.length == 0)) {
            throw new AiFailure("모범답안 임베딩 응답이 올바르지 않아요.");
        }
        return new Embeddings(model, vectors);
    }

    @Override
    public String transcribe(String requestId, byte[] audio, String mediaType, List<String> phraseHints) throws AiFailure {
        var uri = UriComponentsBuilder.fromUriString(base + "/internal/v1/transcriptions/upload")
                .queryParam("locale", "ko-KR").queryParam("requestId", requestId);
        // AI 서버는 50자 이하 힌트를 100개까지 받는다. 값은 변수로 넣어야 B+Tree의 +까지 인코딩된다.
        Map<String, String> hints = new HashMap<>();
        phraseHints.stream().map(String::strip).filter(hint -> !hint.isEmpty() && hint.length() <= MAX_HINT_LENGTH)
                .distinct().limit(MAX_HINTS).forEach(hint -> {
                    String name = "h" + hints.size();
                    hints.put(name, hint);
                    uri.queryParam("phraseHints", "{" + name + "}");
                });
        try {
            String response = speech.post().uri(uri.encode().buildAndExpand(hints).toUri()).contentType(MediaType.parseMediaType(mediaType)).body(audio)
                    .retrieve().body(String.class);
            return json.readTree(response).path("text").asString("");
        } catch (RestClientResponseException failure) {
            int status = failure.getStatusCode().value();
            String code = errorCode(failure);
            // STT 키가 없거나 거절되면 다시 보내도 같다. 다시 시도하게 하면 면접이 그 질문에서 멈춘다.
            boolean notConfigured = NOT_CONFIGURED.equals(code);
            boolean retryable = (status == 408 || status == 429 || status >= 500) && !notConfigured;
            // 키 문제는 모든 답이 글자 없이 기록되므로 오류 로그 화면 기본(오류만)에 보이게 ERROR로 남긴다.
            if (notConfigured) log.error("답변 음성 STT 설정 오류로 글자 없이 기록: status={}, code={}", status, code);
            else log.warn("답변 음성 STT 실패: status={}, code={}, retryable={}", status, code, retryable);
            throw new AiFailure("답변 음성을 글자로 바꾸지 못했어요. 다시 시도해 주세요.", retryable);
        } catch (RestClientException failure) {
            log.warn("답변 음성 STT를 위해 AI 서버에 연결하지 못함: {}", failure.getClass().getSimpleName());
            throw new AiFailure("답변 음성을 글자로 바꾸지 못했어요. 다시 시도해 주세요.", true);
        } catch (JacksonException failure) {
            throw new AiFailure("답변 음성을 글자로 바꾸지 못했어요.");
        }
    }

    /** AI 서버 오류 응답의 code. 읽지 못하면 "-" */
    private String errorCode(RestClientResponseException failure) {
        try {
            String code = json.readTree(failure.getResponseBodyAsString()).path("code").asString("-");
            return code.length() <= 64 ? code : "-";
        } catch (JacksonException unreadable) {
            return "-";
        }
    }

    @Override
    public byte[] synthesize(String requestId, String text, String voice, SpeechRate rate) throws AiFailure {
        ObjectNode body = json.createObjectNode().put("requestId", requestId).put("text", text).put("voice", voice)
                .put("rate", rate.name().toLowerCase(java.util.Locale.ROOT));
        try {
            byte[] audio = turns.post().uri(URI.create(base + "/internal/v1/speech-syntheses"))
                    .contentType(MediaType.APPLICATION_JSON).body(json.writeValueAsString(body))
                    .retrieve().body(byte[].class);
            if (audio == null || audio.length == 0 || audio.length > QuestionSpeech.MAX_BYTES) {
                throw new AiFailure("질문 음성을 만들지 못했어요.");
            }
            return audio;
        } catch (RestClientException failure) {
            throw new AiFailure("질문 음성을 만들지 못했어요.");
        }
    }

    private static void turn(ObjectNode node, Turn turn) {
        node.put("questionId", turn.questionId()).put("kind", turn.main() ? "MAIN" : "FOLLOW_UP")
                .put("text", turn.text()).put("answerText", turn.answerText());
    }

    private JsonNode post(RestClient client, String path, ObjectNode body, String message) throws AiFailure {
        try {
            String response = client.post().uri(URI.create(base + "/internal/v1" + path))
                    .contentType(MediaType.APPLICATION_JSON).body(json.writeValueAsString(body))
                    .retrieve().body(String.class);
            return json.readTree(response);
        } catch (RestClientException | JacksonException failure) {
            // 응답 본문과 예외 메시지에 서류·답변 원문이 섞일 수 있어 정해 둔 문장만 쓴다.
            throw new AiFailure(message);
        }
    }
}
