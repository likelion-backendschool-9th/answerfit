package com.likelion.answerfit.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.likelion.answerfit.auth.adapter.out.token.JwtTokenAdapter;
import com.likelion.answerfit.interview.entity.InterviewQuestion;
import com.likelion.answerfit.question.entity.Category;
import com.likelion.answerfit.question.entity.Question;
import com.likelion.answerfit.question.entity.QuestionMajor;
import com.likelion.answerfit.user.application.port.in.SocialMemberUseCase;
import com.likelion.answerfit.user.application.port.in.SocialSignupCommand;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.SocialProvider;
import com.sun.net.httpserver.HttpServer;

import jakarta.persistence.EntityManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** 저장된 답변 녹화를 AI 서버 STT로 글자로 바꾸는 흐름 */
@SpringBootTest(properties = {"answerfit.question.seed-enabled=false", "answerfit.interview.ai.enabled=true",
        "answerfit.interview.ai.token=test-token"})
@AutoConfigureMockMvc
class InterviewSttIntegrationTest {

    private static final String INTERVIEWS = "/api/v1/interviews";
    // WebM(EBML) 파일 서명으로 시작한다.
    private static final byte[] WEBM = {0x1a, 0x45, (byte) 0xdf, (byte) 0xa3, 1, 2, 3, 4};
    // RIFF....WAVE로 시작하는 WAV 머리말
    private static final byte[] WAV = "RIFF\0\0\0\0WAVEfmt ".getBytes(StandardCharsets.US_ASCII);
    private static final List<Call> CALLS = new CopyOnWriteArrayList<>();
    private static final AtomicReference<Function<Call, Reply>> REPLY = new AtomicReference<>();
    private static final HttpServer AI = createProvider();
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Path STORAGE = temporaryDirectory();

    @Autowired private MockMvc mvc;
    @Autowired private EntityManager em;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private SocialMemberUseCase users;
    @Autowired private JwtTokenAdapter tokens;
    private TransactionTemplate tx;
    private long member;

    record Call(String path, String query, String contentType, byte[] body) {
        JsonNode json() {
            return JSON.readTree(new String(body, StandardCharsets.UTF_8));
        }
    }

    record Reply(int status, String body) {}

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry config) {
        config.add("answerfit.interview.ai.url", () -> "http://127.0.0.1:" + AI.getAddress().getPort());
        config.add("answerfit.storage.directory", STORAGE::toString);
    }

    @AfterAll
    static void stopProvider() {
        AI.stop(0);
    }

    @BeforeEach
    void prepare() {
        tx = new TransactionTemplate(transactions);
        CALLS.clear();
        REPLY.set(call -> reply(call, "B+Tree로 정렬됩니다."));
        String label = UUID.randomUUID().toString();
        member = users.findOrSignUp(new SocialSignupCommand(SocialProvider.KAKAO, label, label + "@example.com", true,
                "회원" + label.substring(0, 8).replace("-", ""))).id();
        bank();
    }

    @Test
    void 답변_음성이_있으면_영상_대신_키워드_힌트와_보내고_다_쓰면_지운다() throws Exception {
        String id = create();
        long question = firstQuestion(id);
        uploadVideo(id, question);
        uploadAudio(id, question, WAV).andExpect(status().isOk());
        String key = question(question).getAudioKey();
        assertThat(key).endsWith(".wav");

        answer(id, question, "{\"seconds\":40}").andExpect(status().isOk());

        Call stt = CALLS.getFirst();
        assertThat(stt.contentType()).startsWith("audio/wav");
        assertThat(stt.body()).isEqualTo(WAV);
        // 기록한 주소는 풀어 쓴 값이다. 보낼 때는 + 를 %2B로 바꿔 보낸다.
        assertThat(stt.query()).contains("phraseHints=B+Tree");
        assertThat(question(question).getAnswerText()).isEqualTo("B+Tree로 정렬됩니다.");
        assertThat(question(question).getAudioKey()).isNull();
        assertThat(STORAGE.resolve(key)).doesNotExist();
        // 답한 질문에는 다시 올릴 수 없다.
        uploadAudio(id, question, WAV).andExpect(status().isConflict());
    }

    @Test
    void 답변_음성은_일시_오류면_남기고_형식이_다르면_받지_않는다() throws Exception {
        String id = create();
        long question = firstQuestion(id);
        uploadAudio(id, question, WEBM).andExpect(status().isBadRequest());
        uploadAudio(id, question, WAV).andExpect(status().isOk());
        String first = question(question).getAudioKey();
        // 다시 올리면 바꾸고 예전 파일은 지운다.
        uploadAudio(id, question, WAV).andExpect(status().isOk());
        String second = question(question).getAudioKey();
        assertThat(second).isNotEqualTo(first);
        assertThat(STORAGE.resolve(first)).doesNotExist();

        REPLY.set(call -> new Reply(503, "{\"code\":\"STT_FAILED\"}"));
        answer(id, question, "{\"seconds\":40}").andExpect(status().isBadGateway());
        assertThat(question(question).getAudioKey()).isEqualTo(second);
        assertThat(STORAGE.resolve(second)).exists();
    }

    @Test
    void 저장된_녹화를_글자로_바꿔_답변에_저장하고_턴_점검에_보낸다() throws Exception {
        String id = create();
        long question = firstQuestion(id);
        uploadVideo(id, question);

        answer(id, question, "{\"seconds\":40}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.followUp").isEmpty());

        Call stt = CALLS.getFirst();
        assertThat(stt.path()).isEqualTo("/internal/v1/transcriptions/upload");
        assertThat(stt.query()).contains("locale=ko-KR").contains("requestId=");
        assertThat(stt.contentType()).startsWith("video/webm");
        assertThat(stt.body()).isEqualTo(WEBM);
        assertThat(CALLS.get(1).path()).isEqualTo("/internal/v1/cs/turn-evaluations");
        assertThat(CALLS.get(1).json().at("/currentTurn/answerText").asString()).isEqualTo("B+Tree로 정렬됩니다.");
        assertThat(question(question).getAnswerText()).isEqualTo("B+Tree로 정렬됩니다.");
        assertThat(question(question).getVideoKey()).isNotNull();
    }

    @Test
    void STT_일시_오류는_답을_기록하지_않고_알려_다시_시도하게_한다() throws Exception {
        String id = create();
        long question = firstQuestion(id);
        uploadVideo(id, question);
        REPLY.set(call -> call.path().endsWith("/upload") ? new Reply(502, "{\"code\":\"STT_FAILED\"}") : reply(call, ""));

        answer(id, question, "{\"seconds\":40}").andExpect(status().isBadGateway());
        assertThat(question(question).getAnsweredAt()).isNull();

        REPLY.set(call -> reply(call, "다시 말한 답입니다."));
        answer(id, question, "{\"seconds\":40}").andExpect(status().isOk());
        assertThat(question(question).getAnswerText()).isEqualTo("다시 말한 답입니다.");
    }

    @Test
    void 글자로_바꿀_수_없는_녹화는_글자_없이_답을_기록한다() throws Exception {
        String id = create();
        long question = firstQuestion(id);
        uploadVideo(id, question);
        REPLY.set(call -> new Reply(400, "{\"code\":\"INVALID_INPUT\"}"));

        answer(id, question, "{\"seconds\":40}").andExpect(status().isOk());

        assertThat(CALLS).hasSize(1);
        assertThat(question(question).getAnsweredAt()).isNotNull();
        assertThat(question(question).getAnswerText()).isNull();
    }

    @Test
    void 무음은_빈_답변으로_턴_점검에_보낸다() throws Exception {
        String id = create();
        long question = firstQuestion(id);
        uploadVideo(id, question);
        REPLY.set(call -> reply(call, ""));

        answer(id, question, "{\"seconds\":5}").andExpect(status().isOk());

        assertThat(CALLS).hasSize(2);
        assertThat(CALLS.get(1).json().at("/currentTurn/answerText").asString()).isEmpty();
        assertThat(question(question).getAnswerText()).isEmpty();
    }

    @Test
    void 녹화가_없거나_텍스트를_직접_보내면_STT를_부르지_않는다() throws Exception {
        String id = create();
        var questions = mainQuestions(id);

        answer(id, questions.get(0), "{\"seconds\":5}").andExpect(status().isOk());
        uploadVideo(id, questions.get(1));
        answer(id, questions.get(1), "{\"seconds\":5,\"transcript\":\"직접 보낸 답\"}").andExpect(status().isOk());

        assertThat(CALLS).extracting(Call::path).doesNotContain("/internal/v1/transcriptions/upload");
        assertThat(question(questions.get(1)).getAnswerText()).isEqualTo("직접 보낸 답");
    }

    private void bank() {
        tx.executeWithoutResult(s -> {
            var category = em.createQuery("select c from Category c where c.major = :major and c.name = '데이터베이스'",
                    Category.class).setParameter("major", QuestionMajor.CS).getResultStream().findFirst().orElseGet(() -> {
                        var created = Category.builder().major(QuestionMajor.CS).name("데이터베이스").build();
                        em.persist(created);
                        return created;
                    });
            for (int index = 0; index < 3; index++) {
                var question = Question.createByAdmin(QuestionMajor.CS, category, "인덱스 원리를 설명해 주세요. " + index,
                        "B+Tree로 정렬해 찾습니다.", null, member);
                em.persist(question);
                em.flush();
                jdbc.update("insert into question_keywords (question_id, keyword, sort_order) values (?, 'B+Tree', 0)",
                        question.getId());
            }
        });
    }

    private String create() throws Exception {
        String response = call(post(INTERVIEWS).contentType(MediaType.APPLICATION_JSON)
                .content("{\"company\":\"private\",\"mode\":\"real\",\"type\":\"cs\",\"count\":3}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(response).at("/data/id").asString();
    }

    private ResultActions uploadAudio(String id, long question, byte[] audio) throws Exception {
        return call(multipart(HttpMethod.PUT, INTERVIEWS + "/" + id + "/questions/" + question + "/audio")
                .file(new MockMultipartFile("audio", "answer.wav", "audio/wav", audio)));
    }

    private void uploadVideo(String id, long question) throws Exception {
        call(multipart(HttpMethod.PUT, INTERVIEWS + "/" + id + "/questions/" + question + "/video")
                .file(new MockMultipartFile("video", "answer.webm", "video/webm", WEBM))).andExpect(status().isOk());
    }

    private ResultActions answer(String id, long question, String body) throws Exception {
        return call(post(INTERVIEWS + "/" + id + "/questions/" + question + "/answer")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions call(AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.issue(member, Role.USER)));
    }

    private List<Long> mainQuestions(String id) throws Exception {
        String response = call(get(INTERVIEWS + "/" + id)).andReturn().getResponse().getContentAsString();
        return JSON.readTree(response).at("/data/questions").valueStream()
                .map(question -> Long.parseLong(question.path("id").asString())).toList();
    }

    private long firstQuestion(String id) throws Exception {
        return mainQuestions(id).getFirst();
    }

    private InterviewQuestion question(long id) {
        return tx.execute(s -> em.find(InterviewQuestion.class, id));
    }

    private static Reply reply(Call call, String text) {
        if (call.path().endsWith("/transcriptions/upload")) {
            return new Reply(200, "{\"requestId\":\"r\",\"text\":%s,\"durationSec\":1.0,\"phraseHintsApplied\":false}"
                    .formatted(JSON.writeValueAsString(text)));
        }
        return new Reply(200, """
                {"requestId":"r","precheck":"VALID","judgment":null,"similarity":null,"branch":null,
                 "recommendedAction":"NEXT_MAIN","followUp":null,"warnings":[],"llm":null}""");
    }

    private static Path temporaryDirectory() {
        try {
            return Files.createTempDirectory("answerfit-stt-test-");
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static HttpServer createProvider() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                var call = new Call(exchange.getRequestURI().getPath(), exchange.getRequestURI().getQuery(),
                        exchange.getRequestHeaders().getFirst("Content-Type"), exchange.getRequestBody().readAllBytes());
                CALLS.add(call);
                Reply reply = REPLY.get().apply(call);
                byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(reply.status(), bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            });
            server.setExecutor(Executors.newFixedThreadPool(2));
            server.start();
            return server;
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
