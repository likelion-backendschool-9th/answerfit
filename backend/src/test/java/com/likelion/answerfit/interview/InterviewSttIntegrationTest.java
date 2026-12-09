package com.likelion.answerfit.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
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
import com.likelion.answerfit.storage.application.port.out.BlobStoragePort;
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
        "answerfit.ai-token.alert-enabled=false", "answerfit.ai-token.poll-enabled=false", "answerfit.error-log.worker-enabled=false",
        "answerfit.interview.ai.token=test-token"})
@AutoConfigureMockMvc
class InterviewSttIntegrationTest {

    // 면접은 영상 보관 날짜가 있어야 만든다.
    private static final String KEEP = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Seoul")).plusDays(7).toString();
    private static final String INTERVIEWS = "/api/v1/interviews";
    // WebM(EBML) 파일 서명으로 시작한다.
    private static final byte[] WEBM = {0x1a, 0x45, (byte) 0xdf, (byte) 0xa3, 1, 2, 3, 4};
    // RIFF....WAVE 서명으로 시작한다.
    private static final byte[] WAV = {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'A', 'V', 'E', 1, 2, 3, 4};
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
    @MockitoSpyBean private BlobStoragePort files;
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
    void 저장된_녹화를_글자로_바꿔_답변에_저장하고_턴_점검에_보낸다() throws Exception {
        String id = create();
        long question = firstQuestion(id);
        uploadVideo(id, question);

        answer(id, question, "{\"seconds\":40}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.followUp").isEmpty());

        Call stt = CALLS.getFirst();
        assertThat(stt.path()).isEqualTo("/internal/v1/transcriptions/upload");
        assertThat(stt.query()).contains("locale=ko-KR").contains("requestId=").contains("phraseHints=B%2BTree");
        assertThat(stt.contentType()).startsWith("video/webm");
        assertThat(stt.body()).isEqualTo(WEBM);
        assertThat(CALLS.get(1).path()).isEqualTo("/internal/v1/cs/turn-evaluations");
        assertThat(CALLS.get(1).json().at("/currentTurn/answerText").asString()).isEqualTo("B+Tree로 정렬됩니다.");
        assertThat(question(question).getAnswerText()).isEqualTo("B+Tree로 정렬됩니다.");
        assertThat(question(question).getVideoKey()).isNotNull();
    }

    @Test
    void 따로_녹음한_음성이_있으면_영상_대신_글자로_바꾸고_답을_기록하면_지운다() throws Exception {
        String id = create();
        var questions = mainQuestions(id);
        uploadVideoWithAudio(id, questions.get(0));
        String audioKey = question(questions.get(0)).getAudioKey();
        assertThat(audioKey).endsWith(".wav");
        assertThat(STORAGE.resolve(audioKey)).exists();

        answer(id, questions.get(0), "{\"seconds\":40}").andExpect(status().isOk());

        assertThat(CALLS.getFirst().contentType()).startsWith("audio/wav");
        assertThat(CALLS.getFirst().body()).isEqualTo(WAV);
        assertThat(STORAGE.resolve(audioKey)).doesNotExist();
        assertThat(question(questions.get(0)).getAudioKey()).isNull();
        assertThat(question(questions.get(0)).getVideoKey()).isNotNull();

        // 답하기 전에 영상을 지우면 음성도 같이 지운다.
        uploadVideoWithAudio(id, questions.get(1));
        String unanswered = question(questions.get(1)).getAudioKey();
        call(delete(INTERVIEWS + "/" + id + "/videos")).andExpect(status().isOk());
        assertThat(STORAGE.resolve(unanswered)).doesNotExist();
        assertThat(question(questions.get(1)).getAudioKey()).isNull();
    }

    @Test
    void 음성을_지우지_못하면_키를_남겨_나갈_때_다시_지운다() throws Exception {
        String id = create();
        long question = firstQuestion(id);
        uploadVideoWithAudio(id, question);
        String audioKey = question(question).getAudioKey();
        org.mockito.Mockito.doThrow(new IOException("디스크 오류")).doCallRealMethod().when(files).delete(audioKey);

        answer(id, question, "{\"seconds\":40}").andExpect(status().isOk());

        assertThat(question(question).getAnswerText()).isEqualTo("B+Tree로 정렬됩니다.");
        assertThat(STORAGE.resolve(audioKey)).exists();
        assertThat(question(question).getAudioKey()).isEqualTo(audioKey);

        call(delete(INTERVIEWS + "/" + id + "/videos")).andExpect(status().isOk());
        assertThat(STORAGE.resolve(audioKey)).doesNotExist();
        assertThat(question(question).getAudioKey()).isNull();
    }

    @Test
    void WAV가_아닌_음성은_받지_않는다() throws Exception {
        String id = create();
        long question = firstQuestion(id);
        call(multipart(HttpMethod.PUT, INTERVIEWS + "/" + id + "/questions/" + question + "/video")
                .file(new MockMultipartFile("video", "answer.webm", "video/webm", WEBM))
                .file(new MockMultipartFile("audio", "answer.wav", "audio/wav", WEBM))).andExpect(status().isBadRequest());

        assertThat(question(question).getVideoKey()).isNull();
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

    @ParameterizedTest
    @ValueSource(strings = {"{\"code\":\"SPEECH_NOT_CONFIGURED\"}", "{\"code\":\"STT_REJECTED\"}"})
    void STT_키가_없거나_STT가_녹음을_거절하면_다시_시도하게_하지_않고_글자_없이_넘어간다(String body) throws Exception {
        String id = create();
        long question = firstQuestion(id);
        uploadVideo(id, question);
        int status = body.contains("NOT_CONFIGURED") ? 503 : 422;
        REPLY.set(call -> new Reply(status, body));

        answer(id, question, "{\"seconds\":40}").andExpect(status().isOk());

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
                .content("{\"company\":\"private\",\"mode\":\"real\",\"type\":\"cs\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(response).at("/data/id").asString();
    }

    private void uploadVideo(String id, long question) throws Exception {
        call(multipart(HttpMethod.PUT, INTERVIEWS + "/" + id + "/questions/" + question + "/video")
                .file(new MockMultipartFile("video", "answer.webm", "video/webm", WEBM))).andExpect(status().isOk());
    }

    private void uploadVideoWithAudio(String id, long question) throws Exception {
        call(multipart(HttpMethod.PUT, INTERVIEWS + "/" + id + "/questions/" + question + "/video")
                .file(new MockMultipartFile("video", "answer.webm", "video/webm", WEBM))
                .file(new MockMultipartFile("audio", "answer.wav", "audio/wav", WAV))).andExpect(status().isOk());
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
                var call = new Call(exchange.getRequestURI().getPath(), exchange.getRequestURI().getRawQuery(),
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
