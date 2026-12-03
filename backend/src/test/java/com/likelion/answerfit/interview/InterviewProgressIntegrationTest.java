package com.likelion.answerfit.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.likelion.answerfit.auth.adapter.out.token.JwtTokenAdapter;
import com.likelion.answerfit.document.entity.DocType;
import com.likelion.answerfit.document.entity.Document;
import com.likelion.answerfit.document.entity.DocumentCompetency;
import com.likelion.answerfit.document.entity.DocumentGroup;
import com.likelion.answerfit.interview.adapter.in.scheduling.ModelAnswerEmbeddingWorker;
import com.likelion.answerfit.interview.adapter.in.scheduling.QuestionSpeechCleanupWorker;
import com.likelion.answerfit.interview.entity.QuestionSpeech;
import com.likelion.answerfit.experience.application.port.out.ExperiencePort;
import com.likelion.answerfit.experience.domain.model.ActivityType;
import com.likelion.answerfit.experience.domain.model.Experience;
import com.likelion.answerfit.experience.domain.model.Experience.Profile;
import com.likelion.answerfit.experience.domain.model.ExperienceDetail;
import com.likelion.answerfit.interview.entity.InterviewQuestion;
import com.likelion.answerfit.interview.entity.InterviewSession;
import com.likelion.answerfit.interview.entity.SessionStatus;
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

@SpringBootTest(properties = {"answerfit.question.seed-enabled=false", "answerfit.interview.ai.enabled=true",
        "answerfit.ai-token.alert-enabled=false", "answerfit.ai-token.poll-enabled=false", "answerfit.error-log.worker-enabled=false",
        "answerfit.interview.ai.token=test-token"})
@AutoConfigureMockMvc
class InterviewProgressIntegrationTest {

    // 면접은 영상 보관 날짜가 있어야 만든다.
    private static final String KEEP = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Seoul")).plusDays(7).toString();
    private static final String INTERVIEWS = "/api/v1/interviews";
    private static final List<Call> CALLS = new CopyOnWriteArrayList<>();
    private static final AtomicReference<Function<Call, Reply>> REPLY = new AtomicReference<>();
    private static final HttpServer AI = createProvider();
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired private MockMvc mvc;
    @Autowired private EntityManager em;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private SocialMemberUseCase users;
    @Autowired private JwtTokenAdapter tokens;
    @Autowired private ModelAnswerEmbeddingWorker embeddings;
    @Autowired private QuestionSpeechCleanupWorker speechCleanup;
    @Autowired private ExperiencePort experiences;
    private TransactionTemplate tx;
    private long member;

    record Call(String path, String token, JsonNode body) {}

    record Reply(int status, String body) {}

    @DynamicPropertySource
    static void provider(DynamicPropertyRegistry config) {
        config.add("answerfit.interview.ai.url", () -> "http://127.0.0.1:" + AI.getAddress().getPort());
    }

    @AfterAll
    static void stopProvider() {
        AI.stop(0);
    }

    @BeforeEach
    void prepare() {
        tx = new TransactionTemplate(transactions);
        CALLS.clear();
        REPLY.set(InterviewProgressIntegrationTest::reply);
        member = member();
    }

    @Test
    void CS_면접을_만들고_질문을_조회한다() throws Exception {
        bank(3);
        String id = create(member, "{\"company\":\"private\",\"mode\":\"practice\",\"type\":\"cs\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}");

        call(get(INTERVIEWS + "/" + id), member).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mode").value("practice")).andExpect(jsonPath("$.data.type").value("cs"))
                .andExpect(jsonPath("$.data.questions.length()").value(3))
                .andExpect(jsonPath("$.data.questions[0].category").value("데이터베이스"))
                .andExpect(jsonPath("$.data.questions[0].hint").value(""));
        assertThat(CALLS).isEmpty();
    }

    @Test
    void 공기업_CS_면접도_만든다() throws Exception {
        bank(3);
        String id = create(member, "{\"company\":\"public\",\"mode\":\"practice\",\"type\":\"cs\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}");

        call(get(INTERVIEWS + "/" + id), member).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.type").value("cs"))
                .andExpect(jsonPath("$.data.questions.length()").value(3));
    }

    @Test
    void 지원하지_않는_설정은_만들지_않는다() throws Exception {
        bank(3);
        for (String body : List.of(
                "{\"company\":\"public\",\"mode\":\"practice\",\"type\":\"pt\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}",
                "{\"company\":\"private\",\"mode\":\"practice\",\"type\":\"pt\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}",
                "{\"company\":\"private\",\"mode\":\"practice\",\"type\":\"cs\",\"count\":9,\"deleteAfter\":\"" + KEEP + "\"}",
                "{\"company\":null,\"mode\":\"practice\",\"type\":\"cs\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}",
                "{\"company\":\"private\",\"mode\":\"fast\",\"type\":\"cs\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}",
                "{\"company\":\"private\",\"mode\":\"practice\",\"type\":\"experience\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}",
                "{\"company\":\"private\",\"mode\":\"practice\",\"sections\":[{\"type\":\"cs\",\"count\":3},{\"type\":\"personality\",\"count\":3}],\"deleteAfter\":\"" + KEEP + "\"}",
                "{\"company\":\"private\",\"mode\":\"real\",\"sections\":[{\"type\":\"cs\",\"count\":3},{\"type\":\"cs\",\"count\":3}],\"deleteAfter\":\"" + KEEP + "\"}",
                "{\"company\":\"private\",\"mode\":\"real\",\"sections\":[{\"type\":\"cs\",\"count\":3},{\"type\":\"pt\",\"count\":3}],\"deleteAfter\":\"" + KEEP + "\"}",
                "{\"company\":\"private\",\"mode\":\"real\",\"sections\":[{\"type\":\"cs\",\"count\":3},{\"type\":\"personality\",\"count\":2}],\"deleteAfter\":\"" + KEEP + "\"}",
                "{\"company\":\"private\",\"mode\":\"real\",\"sections\":[{\"type\":\"cs\",\"count\":3},{\"type\":\"personality\",\"count\":3},{\"type\":\"experience\",\"count\":3},{\"type\":\"pt\",\"count\":3}],\"deleteAfter\":\"" + KEEP + "\"}",
                "{\"company\":\"private\",\"mode\":\"real\",\"sections\":[],\"deleteAfter\":\"" + KEEP + "\"}",
                "{\"company\":\"private\",\"mode\":\"practice\",\"type\":\"cs\",\"count\":3}",
                "{\"company\":\"private\",\"mode\":\"practice\",\"type\":\"cs\",\"count\":3,\"deleteAfter\":\""
                        + LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(51) + "\"}")) {
            call(post(INTERVIEWS).contentType(MediaType.APPLICATION_JSON).content(body), member)
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void 실전_모드는_유형을_순서대로_묶어_섹션마다_질문을_만들고_한도는_1회로_센다() throws Exception {
        bank(4);
        personalityBank(4);
        long group = documents(member);
        String id = create(member, "{\"company\":\"private\",\"mode\":\"real\",\"groupId\":\"" + group + "\",\"deleteAfter\":\"" + KEEP + "\",\"voice\":\"female\",\"speed\":\"fast\",\"coreValues\":[\"도전\"],\"sections\":["
                + "{\"type\":\"experience\",\"count\":3},{\"type\":\"cs\",\"count\":4},{\"type\":\"personality\",\"count\":3}]}");

        var storedSession = tx.execute(status -> em.find(InterviewSession.class, Long.parseLong(id)));
        assertThat(storedSession.getCoreValues()).containsExactly("도전");
        assertThat(storedSession.getSpeechVoice().name()).isEqualTo("FEMALE");
        assertThat(storedSession.getSpeechRate().name()).isEqualTo("FAST");
        assertThat(CALLS.getLast().body().at("/coreValues/0/name").asString()).isEqualTo("도전");
        assertThat(CALLS).extracting(Call::path).containsExactly("/internal/v1/experience/question-sets",
                "/internal/v1/personality/question-sets");
        call(get(INTERVIEWS + "/" + id), member).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.type").value("experience"))
                .andExpect(jsonPath("$.data.sections[0].type").value("experience"))
                .andExpect(jsonPath("$.data.sections[1].type").value("cs"))
                .andExpect(jsonPath("$.data.sections[1].count").value(4))
                .andExpect(jsonPath("$.data.sections[2].type").value("personality"))
                .andExpect(jsonPath("$.data.questions.length()").value(10))
                .andExpect(jsonPath("$.data.questions[2].type").value("experience"))
                .andExpect(jsonPath("$.data.questions[3].type").value("cs"))
                .andExpect(jsonPath("$.data.questions[7].type").value("personality"));
        assertThat(jdbc.queryForList("select interview_type from interview where session_id = ? order by section_order",
                String.class, Long.parseLong(id))).containsExactly("EXPERIENCE", "CS", "PERSONALITY");
        assertThat(jdbc.queryForList("select document_group_id from interview where session_id = ? order by section_order",
                Long.class, Long.parseLong(id))).containsExactly(group, null, group);
        assertThat(jdbc.queryForObject("select count(distinct session_id) from interview where users_id = ?", Long.class, member))
                .isEqualTo(1);
    }

    @Test
    void 출제할_CS_질문이_모자라면_만들지_않는다() throws Exception {
        jdbc.update("update questions set deleted_at = current_timestamp where major = 'CS'");
        bank(2);
        call(post(INTERVIEWS).contentType(MediaType.APPLICATION_JSON)
                .content("{\"company\":\"private\",\"mode\":\"practice\",\"type\":\"cs\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}"), member)
                .andExpect(status().isBadRequest());
    }

    @Test
    void CS_모범답안_임베딩을_저장해_턴_판정에_보내고_모범답안이_바뀌면_다시_만든다() throws Exception {
        jdbc.update("delete from question_embeddings");
        bank(3);
        // 한 번에 100개씩 채운다. 다른 테스트가 남긴 승인 질문까지 모두 채운다.
        for (int round = 0; round < 5; round++) embeddings.fill();
        assertThat(jdbc.queryForObject("""
                select count(*) from questions q where q.major = 'CS' and q.status = 'APPROVED' and q.deleted_at is null
                and q.model_answer is not null and not exists (select 1 from question_embeddings e where e.question_id = q.id)
                """, Integer.class)).isZero();

        String id = create(member, "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"cs\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}");
        long main = firstQuestion(id);
        answer(id, main, "{\"seconds\":42,\"transcript\":\"B+Tree로 정렬됩니다.\"}").andExpect(status().isOk());
        JsonNode stored = CALLS.getLast().body().at("/mainQuestion/modelAnswerEmbedding");
        assertThat(stored.path("model").asString()).isEqualTo("emb-test");
        assertThat(stored.path("vector").get(1).asDouble()).isEqualTo(0.5);

        // 모범답안이 바뀌면 옛 임베딩은 보내지 않고, 다음 실행에서 그 질문만 다시 만든다.
        long bankId = question(main).getBankQuestionId();
        jdbc.update("update questions set model_answer = '바뀐 모범답안' where id = ?", bankId);
        // 두 번째 면접은 첫 면접의 질문만 출제해 바뀐 질문이 반드시 나오게 한다.
        String asked = mainQuestions(id).stream().map(q -> String.valueOf(question(q).getBankQuestionId()))
                .collect(java.util.stream.Collectors.joining(","));
        jdbc.update("update questions set deleted_at = current_timestamp where major = 'CS' and id not in (" + asked + ")");
        String second = create(member, "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"cs\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}");
        long changed = mainQuestions(second).stream().filter(q -> question(q).getBankQuestionId() == bankId).findFirst().orElseThrow();
        CALLS.clear();
        answer(second, changed, "{\"seconds\":42,\"transcript\":\"B+Tree로 정렬됩니다.\"}").andExpect(status().isOk());
        assertThat(CALLS.getLast().body().at("/mainQuestion").has("modelAnswerEmbedding")).isFalse();
        CALLS.clear();
        embeddings.fill();
        assertThat(CALLS).hasSize(1);
        assertThat(CALLS.getFirst().body().path("texts")).hasSize(1);
        assertThat(CALLS.getFirst().body().path("purpose").asString()).isEqualTo("MODEL_ANSWER");
    }

    @Test
    void CS_답변을_판정해_꼬리질문을_만들고_재전송에는_같은_꼬리질문을_돌려준다() throws Exception {
        bank(3);
        String id = create(member, "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"cs\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}");
        long main = firstQuestion(id);

        String followUp = answer(id, main, "{\"seconds\":42,\"transcript\":\"B+Tree로 정렬됩니다.\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.followUp.text").value("카디널리티는요?"))
                .andExpect(jsonPath("$.data.followUp.category").value("데이터베이스"))
                .andReturn().getResponse().getContentAsString();
        String followUpId = JSON.readTree(followUp).at("/data/followUp/id").asString();
        answer(id, main, "{\"seconds\":42,\"transcript\":\"B+Tree로 정렬됩니다.\"}")
                .andExpect(jsonPath("$.data.followUp.id").value(followUpId));

        assertThat(CALLS).hasSize(1);
        JsonNode body = CALLS.getFirst().body();
        assertThat(CALLS.getFirst().path()).isEqualTo("/internal/v1/cs/turn-evaluations");
        assertThat(CALLS.getFirst().token()).isEqualTo("test-token");
        assertThat(body.at("/mainQuestion/modelAnswer").asString()).isEqualTo("B+Tree로 정렬해 찾습니다.");
        assertThat(body.at("/mainQuestion/keywords/0").asString()).isEqualTo("B+Tree");
        assertThat(body.at("/currentTurn/answerText").asString()).isEqualTo("B+Tree로 정렬됩니다.");
        assertThat(body.path("supplementUsed").asBoolean()).isFalse();
        var mainQuestion = question(main);
        assertThat(mainQuestion.getAnswerSeconds()).isEqualTo((short) 42);
        assertThat(mainQuestion.getAnswerPrecheck()).isEqualTo("VALID");
        assertThat(JSON.readTree(mainQuestion.getRubricMeta()).path("similarity").asDouble()).isEqualTo(0.9);
        assertThat(JSON.readTree(mainQuestion.getRubricMeta()).at("/judgment/offTopic").asBoolean()).isFalse();
        var followUpQuestion = question(Long.parseLong(followUpId));
        assertThat(followUpQuestion.getMainQuestion().getId()).isEqualTo(main);
        assertThat(JSON.readTree(followUpQuestion.getRubricMeta()).path("followUpType").asString()).isEqualTo("SUPPLEMENT");

        // 꼬리질문의 답은 판정해 저장하지만 다시 꼬리질문을 만들지 않는다.
        answer(id, Long.parseLong(followUpId), "{\"seconds\":10,\"transcript\":\"범위를 못 좁힙니다.\"}")
                .andExpect(jsonPath("$.data.followUp").isEmpty());
        assertThat(CALLS.get(1).body().path("supplementUsed").asBoolean()).isTrue();
        assertThat(CALLS.get(1).body().at("/previousTurns/0/questionId").asLong()).isEqualTo(main);
    }

    @Test
    void 답변_텍스트가_없거나_AI가_실패해도_답을_기록하고_다음으로_넘어간다() throws Exception {
        bank(3);
        String id = create(member, "{\"company\":\"private\",\"mode\":\"practice\",\"type\":\"cs\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}");
        var questions = mainQuestions(id);

        answer(id, questions.get(0), "{\"seconds\":30}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.followUp").isEmpty());
        assertThat(CALLS).isEmpty();
        REPLY.set(call -> new Reply(504, "{\"code\":\"LLM_TIMEOUT\"}"));
        answer(id, questions.get(1), "{\"seconds\":30,\"transcript\":\"답입니다.\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.followUp").isEmpty());

        assertThat(question(questions.get(0)).getAnsweredAt()).isNotNull();
        assertThat(question(questions.get(1)).getAnswerText()).isEqualTo("답입니다.");
        assertThat(question(questions.get(1)).getAnswerPrecheck()).isNull();
    }

    @Test
    void 시선_점수는_0에서_100만_받고_없으면_측정_없음으로_둔다() throws Exception {
        bank(3);
        String id = create(member, "{\"company\":\"private\",\"mode\":\"practice\",\"type\":\"cs\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}");
        var questions = mainQuestions(id);

        answer(id, questions.get(0), "{\"seconds\":30,\"gazeScore\":101}").andExpect(status().isBadRequest());
        answer(id, questions.get(0), "{\"seconds\":30,\"gazeScore\":-1}").andExpect(status().isBadRequest());
        assertThat(question(questions.get(0)).getAnsweredAt()).isNull();

        answer(id, questions.get(0), "{\"seconds\":30,\"gazeScore\":72}").andExpect(status().isOk());
        answer(id, questions.get(1), "{\"seconds\":30,\"gazeScore\":null}").andExpect(status().isOk());
        assertThat(question(questions.get(0)).getGazeScore()).isEqualTo((short) 72);
        assertThat(question(questions.get(1)).getGazeScore()).isNull();
    }

    @Test
    void 종료하면_묻지_않은_꼬리질문을_지우고_분석을_시작한다() throws Exception {
        bank(3);
        String id = create(member, "{\"company\":\"private\",\"mode\":\"practice\",\"type\":\"cs\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}");
        long main = firstQuestion(id);
        answer(id, main, "{\"seconds\":20,\"transcript\":\"정렬됩니다.\"}").andExpect(jsonPath("$.data.followUp.id").exists());

        call(post(INTERVIEWS + "/" + id + "/finish"), member).andExpect(status().isOk());
        call(post(INTERVIEWS + "/" + id + "/finish"), member).andExpect(status().isOk());

        assertThat(session(Long.parseLong(id)).getStatus()).isEqualTo(SessionStatus.ANALYZING);
        assertThat(jdbc.queryForObject("select count(*) from interview_questions where session_id = ?", Long.class,
                Long.parseLong(id))).isEqualTo(3);
        answer(id, main, "{\"seconds\":1}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-601"));
        call(get(INTERVIEWS + "/" + id), member).andExpect(status().isNotFound());
    }

    @Test
    void 다른_회원의_면접은_보거나_답하거나_끝낼_수_없다() throws Exception {
        bank(3);
        String id = create(member, "{\"company\":\"private\",\"mode\":\"practice\",\"type\":\"cs\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}");
        long main = firstQuestion(id);
        long other = member();

        call(get(INTERVIEWS + "/" + id), other).andExpect(status().isNotFound());
        call(post(INTERVIEWS + "/" + id + "/questions/" + main + "/answer").contentType(MediaType.APPLICATION_JSON)
                .content("{\"seconds\":1}"), other).andExpect(status().isForbidden());
        call(post(INTERVIEWS + "/" + id + "/finish"), other).andExpect(status().isForbidden());
        assertThat(question(main).getAnsweredAt()).isNull();
    }

    @Test
    void 경험_면접은_서류와_직무역량으로_질문을_만들고_꼬리질문의_probeId를_기록한다() throws Exception {
        long group = documents(member);
        experiences.create(Experience.create(member, new Profile("동아리 웹 개발", null, null, null, null, null), List.of(ExperienceDetail.of(null, List.of(), "내용", null))), null);
        experiences.create(Experience.create(member, new Profile("주문 서비스 인턴", ActivityType.INTERN, null, null, "앤서핏", "백엔드"),
                List.of(ExperienceDetail.of(null, List.of("인덱스"), "슬로우 쿼리 개선", "0.4초"))), null);
        experiences.create(Experience.create(member(), new Profile("다른 회원 경험", null, null, null, null, null), List.of(ExperienceDetail.of(null, List.of(), "내용", null))), null);
        String id = create(member, "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"experience\",\"count\":3,\"groupId\":\""
                + group + "\",\"deleteAfter\":\"" + KEEP + "\"}");

        JsonNode generation = CALLS.getFirst().body();
        assertThat(CALLS.getFirst().path()).isEqualTo("/internal/v1/experience/question-sets");
        assertThat(generation.path("questionCount").asInt()).isEqualTo(3);
        assertThat(generation.at("/documents/0/text").asString()).contains("0.4초");
        assertThat(generation.at("/competencies/0/name").asString()).isEqualTo("대용량 트래픽");
        // 본인 경험만, 최근 것부터 보낸다.
        assertThat(generation.at("/experiences").size()).isEqualTo(2);
        assertThat(generation.at("/experiences/0/title").asString()).isEqualTo("주문 서비스 인턴");
        assertThat(generation.at("/experiences/0/activityType").asString()).isEqualTo("INTERN");
        assertThat(generation.at("/experiences/0/myPosition").asString()).isEqualTo("백엔드");
        assertThat(generation.at("/experiences/0/details/0/keyword/0").asString()).isEqualTo("인덱스");
        assertThat(generation.at("/experiences/0/details/0/performance").asString()).isEqualTo("0.4초");
        assertThat(generation.at("/experiences/1/activityType").isNull()).isTrue();
        call(get(INTERVIEWS + "/" + id), member).andExpect(jsonPath("$.data.questions[0].category").value("경험 면접"))
                .andExpect(jsonPath("$.data.questions[0].hint").value("지표를 말해 보세요."));
        long main = firstQuestion(id);
        assertThat(JSON.readTree(question(main).getRubricMeta()).at("/rubricMeta/targetUnitIds/0").asString()).isEqualTo("U2");

        String response = answer(id, main, "{\"seconds\":50,\"transcript\":\"슬로우 쿼리를 봤습니다.\"}")
                .andReturn().getResponse().getContentAsString();
        long followUp = JSON.readTree(response).at("/data/followUp/id").asLong();

        JsonNode turn = CALLS.get(1).body();
        assertThat(CALLS.get(1).path()).isEqualTo("/internal/v1/experience/turn-checks");
        assertThat(turn.at("/mainQuestion/rubricMeta/targetCriteriaIds/0").asString()).isEqualTo("U2-C1");
        assertThat(JSON.readTree(question(followUp).getRubricMeta()).path("probeId").asString()).isEqualTo("U2-C4");
        answer(id, followUp, "{\"seconds\":10,\"transcript\":\"테스트를 추가했습니다.\"}");
        assertThat(CALLS.get(2).body().at("/askedProbeIds/0").asString()).isEqualTo("U2-C4");
    }

    @Test
    void 경험_정리는_0개_10개_11개에서도_최근_열개까지만_전달한다() throws Exception {
        experiences.create(Experience.create(member(), new Profile("다른 회원 경험", null, null, null, null, null),
                List.of(ExperienceDetail.of(null, List.of(), "비공개", null))), null);
        for (int count : List.of(0, 10, 11)) {
            long owner = member();
            long group = documents(owner);
            for (int i = 0; i < count; i++) {
                experiences.create(Experience.create(owner, new Profile("경험" + i, null, null, null, null, null),
                        List.of(ExperienceDetail.of(null, List.of(), "내용", null))), null);
            }
            CALLS.clear();
            create(owner, "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"experience\",\"count\":3,\"groupId\":\"" + group + "\",\"deleteAfter\":\"" + KEEP + "\"}");
            JsonNode sent = CALLS.getFirst().body().path("experiences");
            assertThat(sent.size()).isEqualTo(Math.min(count, 10));
            for (int i = 0; i < sent.size(); i++) {
                assertThat(sent.get(i).path("title").asString()).isEqualTo("경험" + (count - i - 1));
            }
        }
    }

    @Test
    void 긴_경험_정리도_전체_텍스트_예산을_지키고_원본은_유지한다() throws Exception {
        long group = documents(member);
        String longText = "😀".repeat(2500);
        var details = java.util.stream.IntStream.range(0, 20)
                .mapToObj(i -> ExperienceDetail.of(null, List.of("키워드"), longText, longText)).toList();
        long first = 0;
        for (int i = 0; i < 10; i++) {
            var saved = experiences.create(Experience.create(member, new Profile("긴 경험" + i, null, null, null, "기관", "역할"), details), null);
            if (i == 0) first = saved.getId();
        }
        create(member, "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"experience\",\"count\":3,\"groupId\":\"" + group + "\",\"deleteAfter\":\"" + KEEP + "\"}");
        JsonNode sent = CALLS.getFirst().body().path("experiences");
        assertThat(sent.size()).isEqualTo(10);
        assertThat(textLength(sent)).isLessThanOrEqualTo(15_000);
        assertThat(textLength(sent)).isGreaterThan(14_900);
        long firstId = first;
        String original = tx.execute(status -> experiences.findByIdAndUserId(firstId, member).orElseThrow()
                .getDetails().getFirst().getContent());
        assertThat(original).isEqualTo(longText);
    }

    private static int textLength(JsonNode node) {
        if (node.isString()) {
            String text = node.asString();
            if (!text.isEmpty()) assertThat(Character.isHighSurrogate(text.charAt(text.length() - 1))).isFalse();
            return text.length();
        }
        int total = 0;
        for (JsonNode child : node) total += textLength(child);
        return total;
    }

    @Test
    void 남의_서류_그룹으로는_경험_면접을_만들_수_없다() throws Exception {
        long group = documents(member());
        call(post(INTERVIEWS).contentType(MediaType.APPLICATION_JSON).content(
                "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"experience\",\"count\":3,\"groupId\":\"" + group + "\",\"deleteAfter\":\"" + KEEP + "\"}"),
                member).andExpect(status().isBadRequest());
        assertThat(CALLS).isEmpty();
    }

    @Test
    void 계정당_한도를_다_쓰면_면접을_만들지_않는다() throws Exception {
        bank(3);
        jdbc.update("update users set interview_limit = 1 where id = ?", member);
        String body = "{\"company\":\"private\",\"mode\":\"practice\",\"type\":\"cs\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}";
        create(member, body);

        call(post(INTERVIEWS).contentType(MediaType.APPLICATION_JSON).content(body), member)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-602"));
    }

    @Test
    void 무제한이면_기본_한도를_넘어도_면접을_만든다() throws Exception {
        bank(3);
        jdbc.update("update users set interview_limit = 1, interview_unlimited = true where id = ?", member);
        String body = "{\"company\":\"private\",\"mode\":\"practice\",\"type\":\"cs\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}";
        for (int round = 0; round < 4; round++) create(member, body);
    }

    @Test
    void 한도가_0이면_AI로_질문을_만들기_전에_막는다() throws Exception {
        long group = documents(member);
        jdbc.update("update users set interview_limit = 0 where id = ?", member);
        call(post(INTERVIEWS).contentType(MediaType.APPLICATION_JSON).content(
                "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"experience\",\"count\":3,\"groupId\":\"" + group + "\",\"deleteAfter\":\"" + KEEP + "\"}"),
                member).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-602"));
        assertThat(CALLS).isEmpty();
    }

    @Test
    void AI_생성_도중_한도가_소진되면_경험과_인성_면접을_저장하지_않는다() throws Exception {
        long group = documents(member);
        personalityBank(4);
        for (String type : List.of("experience", "personality")) {
            jdbc.update("update users set interview_limit = 1 where id = ?", member);
            CALLS.clear();
            REPLY.set(call -> {
                jdbc.update("update users set interview_limit = 0 where id = ?", member);
                return reply(call);
            });
            String body = "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"" + type
                    + "\",\"count\":3,\"groupId\":\"" + group + "\",\"deleteAfter\":\"" + KEEP + "\"}";
            call(post(INTERVIEWS).contentType(MediaType.APPLICATION_JSON).content(body), member)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-602"));
            assertThat(CALLS).hasSize(1);
            assertThat(jdbc.queryForObject("select count(*) from interview where users_id = ?", Long.class, member)).isZero();
        }
    }

    @Test
    void 마지막_한_회를_동시에_요청하면_하나만_저장한다() throws Exception {
        bank(3);
        jdbc.update("update users set interview_limit = 1 where id = ?", member);
        String body = "{\"company\":\"private\",\"mode\":\"practice\",\"type\":\"cs\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}";
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var tasks = IntStream.range(0, 2).mapToObj(i -> pool.submit(() -> {
                start.await();
                return call(post(INTERVIEWS).contentType(MediaType.APPLICATION_JSON).content(body), member)
                        .andReturn().getResponse();
            })).toList();
            start.countDown();
            var results = new ArrayList<Integer>();
            for (var task : tasks) {
                var response = task.get(10, TimeUnit.SECONDS);
                results.add(response.getStatus());
                if (response.getStatus() == 409) assertThat(response.getContentAsString()).contains("BACKEND-BUSINESS-602");
            }
            assertThat(results).containsExactlyInAnyOrder(201, 409);
        }
        assertThat(jdbc.queryForObject("select count(*) from interview where users_id = ?", Long.class, member)).isEqualTo(1);
    }

    @Test
    void 인성_면접은_능력단위가_있는_질문을_보내고_전에_받은_질문을_알린다() throws Exception {
        var bank = personalityBank(4);
        String body = "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"personality\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}";
        String first = create(member, body);
        call(post(INTERVIEWS + "/" + first + "/finish"), member);
        String id = create(member, body);

        JsonNode plan = CALLS.get(1).body();
        assertThat(CALLS.get(1).path()).isEqualTo("/internal/v1/personality/question-sets");
        assertThat(plan.at("/bankCandidates").size()).isGreaterThanOrEqualTo(4);
        assertThat(plan.at("/bankCandidates/0/unitId").asString()).isNotBlank();
        assertThat(plan.at("/excludedBankQuestionIds").size()).isEqualTo(3);
        assertThat(plan.at("/coreValues").size()).isZero();
        call(get(INTERVIEWS + "/" + id), member).andExpect(jsonPath("$.data.type").value("personality"))
                .andExpect(jsonPath("$.data.questions.length()").value(3));
        long main = firstQuestion(id);
        var question = question(main);
        assertThat(bank).contains(question.getBankQuestionId());
        assertThat(question.getIntent()).isEqualTo("협업");
        assertThat(JSON.readTree(question.getRubricMeta()).at("/rubricMeta/targetUnitIds/0").asString()).isEqualTo("U1");

        String response = answer(id, main, "{\"seconds\":30,\"transcript\":\"그런 경험이 없습니다\"}")
                .andReturn().getResponse().getContentAsString();
        long followUp = JSON.readTree(response).at("/data/followUp/id").asLong();
        Call turn = CALLS.get(2);
        assertThat(turn.path()).isEqualTo("/internal/v1/personality/turn-checks");
        assertThat(turn.body().path("situationalMode").asBoolean()).isFalse();
        answer(id, followUp, "{\"seconds\":20,\"transcript\":\"먼저 상대 의견을 듣겠습니다.\"}");
        assertThat(CALLS.get(3).body().path("situationalMode").asBoolean()).isTrue();
        assertThat(CALLS.get(3).body().at("/askedProbeIds/0").asString()).isEqualTo("SITUATIONAL");
    }

    @Test
    void 인성_면접은_직접_입력한_핵심가치를_정리해_회차에_저장하고_질문_생성에_보낸다() throws Exception {
        personalityBank(4);
        String id = create(member, "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"personality\",\"count\":3,"
                + "\"deleteAfter\":\"" + KEEP + "\",\"coreValues\":[\" 고객 중심 \",\"도전\",\"도전\",\"\"]}");

        JsonNode plan = CALLS.getFirst().body();
        assertThat(plan.at("/coreValues").size()).isEqualTo(2);
        assertThat(plan.at("/coreValues/0/name").asString()).isEqualTo("고객 중심");
        assertThat(plan.at("/coreValues/0/coreValueId").isMissingNode()).isTrue();
        assertThat(plan.at("/coreValues/1/name").asString()).isEqualTo("도전");
        List<String> saved = tx.execute(s -> em.find(InterviewSession.class, Long.parseLong(id)).getCoreValues());
        assertThat(saved).containsExactly("고객 중심", "도전");
        var generated = question(firstQuestion(id));
        assertThat(generated.getBankQuestionId()).isNull();
        assertThat(generated.getQuestionText()).contains("고객 중심");
        assertThat(mainQuestions(id)).hasSize(3);
        assertThat(mainQuestions(id).stream().skip(1).map(this::question))
                .allSatisfy(question -> assertThat(question.getBankQuestionId()).isNotNull());
    }

    @Test
    void 핵심가치는_인성_면접에서_5개까지_각_30자_이내만_받는다() throws Exception {
        personalityBank(4);
        String six = "[\"가\",\"나\",\"다\",\"라\",\"마\",\"바\"]";
        String tooLong = "[\"" + "가".repeat(31) + "\"]";
        for (String body : List.of(
                "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"personality\",\"count\":3,\"coreValues\":" + six + "}",
                "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"personality\",\"count\":3,\"coreValues\":" + tooLong + "}",
                "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"cs\",\"count\":3,\"coreValues\":[\"도전\"]}")) {
            call(post(INTERVIEWS).contentType(MediaType.APPLICATION_JSON).content(body.substring(0, body.length() - 1) + ",\"deleteAfter\":\"" + KEEP + "\"}"), member)
                    .andExpect(status().isBadRequest());
        }
        assertThat(CALLS).isEmpty();
    }

    @Test
    void 인성_질문은_보낸_후보만_받고_문장은_문제은행_값을_쓴다() throws Exception {
        personalityBank(4);
        String body = "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"personality\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}";
        // AI가 문장을 바꿔 보내도 문제은행 문장을 저장한다.
        REPLY.set(call -> rewrite(reply(call), "\"text\":\"바뀐 문장\""));
        String id = create(member, body);
        var question = question(firstQuestion(id));
        assertThat(question.getQuestionText()).isNotEqualTo("바뀐 문장")
                .isEqualTo(tx.execute(s -> em.find(Question.class, question.getBankQuestionId()).getContent()));

        // 보낸 적 없는 ID가 섞여 개수가 모자라면 면접을 만들지 않는다.
        REPLY.set(call -> rewrite(reply(call), "\"bankQuestionId\":999999"));
        call(post(INTERVIEWS).contentType(MediaType.APPLICATION_JSON).content(body), member)
                .andExpect(status().isBadGateway());
    }

    /** 인성 질문 계획 응답의 첫 질문 필드 하나를 바꾼다. */
    private static Reply rewrite(Reply reply, String field) {
        String key = field.substring(0, field.indexOf(':') + 1);
        return new Reply(reply.status(), reply.body().replaceFirst(java.util.regex.Pattern.quote(key) + "(\"[^\"]*\"|\\d+)",
                java.util.regex.Matcher.quoteReplacement(field)));
    }

    @Test
    void 인성_면접은_서류_그룹의_핵심가치를_보내고_가치_질문을_저장한다() throws Exception {
        personalityBank(4);
        long group = documents(member);
        tx.executeWithoutResult(s -> {
            var jd = em.createQuery("select d from Document d where d.documentGroup.id = :group and d.docType = :type",
                    Document.class).setParameter("group", group).setParameter("type", DocType.JOB_DESCRIPTION).getSingleResult();
            em.persist(DocumentCompetency.builder().document(jd).name("고객 중심").description("고객에서 출발")
                    .evidence("대용량 트래픽을 처리합니다").sortOrder(0)
                    .kind(com.likelion.answerfit.document.entity.CompetencyKind.CORE_VALUE).build());
        });

        String id = create(member, "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"personality\",\"count\":3,"
                + "\"groupId\":\"" + group + "\",\"deleteAfter\":\"" + KEEP + "\"}");

        JsonNode plan = CALLS.getFirst().body();
        assertThat(plan.at("/coreValues").size()).isEqualTo(1);
        assertThat(plan.at("/coreValues/0/name").asString()).isEqualTo("고객 중심");
        var value = question(firstQuestion(id));
        assertThat(value.getBankQuestionId()).isNull();
        assertThat(value.getQuestionText()).contains("고객 중심");
        call(get(INTERVIEWS + "/" + id), member).andExpect(jsonPath("$.data.questions.length()").value(3));

        CALLS.clear();
        create(member, "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"personality\",\"count\":3,"
                + "\"groupId\":\"" + group + "\",\"deleteAfter\":\"" + KEEP
                + "\",\"coreValues\":[\"도전\",\"고객 중심\"]}");
        JsonNode combined = CALLS.getFirst().body().path("coreValues");
        assertThat(combined.size()).isEqualTo(2);
        assertThat(combined.get(0).path("name").asString()).isEqualTo("도전");
        assertThat(combined.get(1).path("name").asString()).isEqualTo("고객 중심");

        // 보내지 않은 가치의 질문은 받지 않는다. 그래서 개수가 모자라 실패한다.
        REPLY.set(call -> rewrite(reply(call), "\"coreValueId\":999999"));
        call(post(INTERVIEWS).contentType(MediaType.APPLICATION_JSON).content(
                "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"personality\",\"count\":3,\"groupId\":\""
                        + group + "\",\"deleteAfter\":\"" + KEEP + "\"}"), member).andExpect(status().isBadGateway());
    }

    @Test
    void 능력단위가_있는_인성_질문이_모자라면_만들지_않는다() throws Exception {
        jdbc.update("update questions set rubric_unit_id = null where major = 'PERSONALITY'");
        call(post(INTERVIEWS).contentType(MediaType.APPLICATION_JSON)
                .content("{\"company\":\"private\",\"mode\":\"real\",\"type\":\"personality\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}"), member)
                .andExpect(status().isBadRequest());
        assertThat(CALLS).isEmpty();
    }

    private List<Long> personalityBank(int count) {
        return tx.execute(s -> {
            var category = em.createQuery("select c from Category c where c.major = :major and c.name = '협업'",
                    Category.class).setParameter("major", QuestionMajor.PERSONALITY).getResultStream().findFirst()
                    .orElseGet(() -> {
                        var created = Category.builder().major(QuestionMajor.PERSONALITY).name("협업").build();
                        em.persist(created);
                        return created;
                    });
            List<Long> ids = new java.util.ArrayList<>();
            for (int index = 0; index < count; index++) {
                var question = Question.createByAdmin(QuestionMajor.PERSONALITY, category, "의견이 달랐던 경험 " + index,
                        null, null, member);
                question.assignRubricUnit("U" + (index % 4 + 1));
                em.persist(question);
                em.flush();
                ids.add(question.getId());
            }
            return ids;
        });
    }

    @Test
    void 만든_지_30일이_지난_질문_음성은_지운다() {
        jdbc.update("delete from question_speeches");
        tx.executeWithoutResult(s -> {
            em.persist(new QuestionSpeech("old", "ko-KR-InJoonNeural", new byte[] {1}));
            em.persist(new QuestionSpeech("new", "ko-KR-InJoonNeural", new byte[] {1}));
        });
        jdbc.update("update question_speeches set created_at = ? where speech_key = 'old'",
                java.sql.Timestamp.from(java.time.Instant.now().minus(java.time.Duration.ofDays(31))));

        speechCleanup.cleanup();

        assertThat(jdbc.queryForList("select speech_key from question_speeches", String.class)).containsExactly("new");
    }

    @Test
    void 질문_음성을_만들고_같은_문장은_저장한_음성을_다시_쓴다() throws Exception {
        // 다른 테스트가 같은 문제은행 문장의 음성을 이미 저장했을 수 있다.
        jdbc.update("delete from question_speeches");
        bank(3);
        String id = create(member, "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"cs\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}");
        long question = firstQuestion(id);
        String text = question(question).getQuestionText();

        byte[] first = call(get(INTERVIEWS + "/" + id + "/questions/" + question + "/speech"), member)
                .andExpect(status().isOk()).andExpect(header().string("Content-Type", "audio/mpeg"))
                .andReturn().getResponse().getContentAsByteArray();
        byte[] second = call(get(INTERVIEWS + "/" + id + "/questions/" + question + "/speech"), member)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();

        assertThat(new String(first, StandardCharsets.UTF_8)).isEqualTo("ID3-" + text);
        assertThat(second).isEqualTo(first);
        assertThat(CALLS).hasSize(1);
        assertThat(CALLS.getFirst().path()).isEqualTo("/internal/v1/speech-syntheses");
        assertThat(CALLS.getFirst().body().path("voice").asString()).isEqualTo("ko-KR-InJoonNeural");
        assertThat(CALLS.getFirst().body().path("rate").asString()).isEqualTo("normal");
    }

    @Test
    void 고른_목소리와_속도로_질문을_읽고_속도가_다르면_따로_저장한다() throws Exception {
        jdbc.update("delete from question_speeches");
        bank(3);
        String fast = create(member, "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"cs\",\"count\":3,"
                + "\"voice\":\"female\",\"speed\":\"fast\",\"deleteAfter\":\"" + KEEP + "\"}");
        long question = firstQuestion(fast);
        call(get(INTERVIEWS + "/" + fast + "/questions/" + question + "/speech"), member).andExpect(status().isOk());

        assertThat(CALLS.getFirst().body().path("voice").asString()).isEqualTo("ko-KR-SunHiNeural");
        assertThat(CALLS.getFirst().body().path("rate").asString()).isEqualTo("fast");
        // 같은 문장도 보통 속도로 들으면 새로 만든다.
        call(get(INTERVIEWS + "/speech-sample?voice=female&speed=normal"), member).andExpect(status().isOk());
        call(get(INTERVIEWS + "/speech-sample?voice=female&speed=slow"), member).andExpect(status().isOk());
        assertThat(CALLS).hasSize(3);
        assertThat(CALLS.get(2).body().path("rate").asString()).isEqualTo("slow");
        call(get(INTERVIEWS + "/speech-sample?voice=robot"), member).andExpect(status().isBadRequest());
        call(post(INTERVIEWS).contentType(MediaType.APPLICATION_JSON).content(
                "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"cs\",\"count\":3,\"speed\":\"turbo\"}"), member)
                .andExpect(status().isBadRequest());
    }

    @Test
    void 질문_음성은_본인의_진행_중인_면접만_받고_실패한_음성은_저장하지_않는다() throws Exception {
        bank(3);
        String id = create(member, "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"cs\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}");
        long question = firstQuestion(id);
        String speech = INTERVIEWS + "/" + id + "/questions/" + question + "/speech";
        jdbc.update("delete from question_speeches");

        call(get(speech), member()).andExpect(status().isForbidden());
        REPLY.set(call -> new Reply(503, "{\"code\":\"TTS_FAILED\"}"));
        call(get(speech), member).andExpect(status().isBadGateway());
        REPLY.set(InterviewProgressIntegrationTest::reply);
        call(get(speech), member).andExpect(status().isOk());
        assertThat(CALLS).hasSize(2);

        call(post(INTERVIEWS + "/" + id + "/finish"), member).andExpect(status().isOk());
        call(get(speech), member).andExpect(status().isConflict());
    }

    @Test
    void 생성된_질문의_음성은_저장하지_않는다() throws Exception {
        jdbc.update("delete from question_speeches");
        bank(3);
        String id = create(member, "{\"company\":\"private\",\"mode\":\"real\",\"type\":\"cs\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}");
        // 꼬리질문·서류 기반 질문처럼 회원 답변에서 나온 문장
        long generated = tx.execute(s -> {
            var session = em.find(InterviewSession.class, Long.valueOf(id));
            var question = InterviewQuestion.createGenerated(session, com.likelion.answerfit.interview.entity.InterviewType.CS, (short) 9,
                    "말씀하신 결제 장애는 어떻게 복구했나요?", null, null, null);
            em.persist(question);
            return question.getId();
        });
        String speech = INTERVIEWS + "/" + id + "/questions/" + generated + "/speech";

        call(get(speech), member).andExpect(status().isOk());
        call(get(speech), member).andExpect(status().isOk());

        assertThat(CALLS).hasSize(2);
        assertThat(jdbc.queryForObject("select count(*) from question_speeches", Integer.class)).isZero();
    }

    @Test
    void 면접_준비_화면의_미리_듣기_음성을_받는다() throws Exception {
        byte[] audio = call(get(INTERVIEWS + "/speech-sample"), member).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(audio, StandardCharsets.UTF_8)).isEqualTo("ID3-안녕하세요. 면접관 목소리가 잘 들리나요?");
    }

    private String create(long memberId, String body) throws Exception {
        String response = call(post(INTERVIEWS).contentType(MediaType.APPLICATION_JSON).content(body), memberId)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(response).at("/data/id").asString();
    }

    private ResultActions answer(String id, long question, String body) throws Exception {
        return call(post(INTERVIEWS + "/" + id + "/questions/" + question + "/answer")
                .contentType(MediaType.APPLICATION_JSON).content(body), member);
    }

    private ResultActions call(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
            long memberId) throws Exception {
        return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.issue(memberId, Role.USER)));
    }

    private List<Long> mainQuestions(String id) throws Exception {
        String response = call(get(INTERVIEWS + "/" + id), member).andReturn().getResponse().getContentAsString();
        JsonNode questions = JSON.readTree(response).at("/data/questions");
        return questions.valueStream().map(question -> Long.parseLong(question.path("id").asString())).toList();
    }

    private long firstQuestion(String id) throws Exception {
        return mainQuestions(id).getFirst();
    }

    private long member() {
        String label = UUID.randomUUID().toString();
        return users.findOrSignUp(new SocialSignupCommand(SocialProvider.KAKAO, label, label + "@example.com", true,
                "회원" + label.substring(0, 8).replace("-", ""))).id();
    }

    private void bank(int count) {
        tx.executeWithoutResult(s -> {
            var category = em.createQuery("select c from Category c where c.major = :major and c.name = '데이터베이스'",
                    Category.class).setParameter("major", QuestionMajor.CS).getResultStream().findFirst().orElseGet(() -> {
                        var created = Category.builder().major(QuestionMajor.CS).name("데이터베이스").build();
                        em.persist(created);
                        return created;
                    });
            for (int index = 0; index < count; index++) {
                var question = Question.createByAdmin(QuestionMajor.CS, category, "인덱스 원리를 설명해 주세요. " + index,
                        "B+Tree로 정렬해 찾습니다.", null, member);
                em.persist(question);
                em.flush();
                jdbc.update("insert into question_keywords (question_id, keyword, sort_order) values (?, 'B+Tree', 0)",
                        question.getId());
            }
            // 다른 테스트가 만든 질문은 출제하지 않는다.
            jdbc.update("update questions set deleted_at = current_timestamp where major = 'CS' and category_id <> ?",
                    category.getId());
        });
    }

    private long documents(long owner) {
        return tx.execute(s -> {
            var group = DocumentGroup.builder().userId(owner).name("지원 서류").build();
            em.persist(group);
            em.persist(Document.createFromText(owner, group, DocType.COVER_LETTER, "자기소개서",
                    "주문 조회 응답 시간을 3초에서 0.4초로 줄였습니다."));
            var jd = Document.createFromText(owner, group, DocType.JOB_DESCRIPTION, "공고", "대용량 트래픽을 처리합니다.");
            em.persist(jd);
            em.persist(DocumentCompetency.builder().document(jd).name("대용량 트래픽").description("트래픽 처리")
                    .evidence("대용량 트래픽을 처리합니다").sortOrder(0).build());
            return group.getId();
        });
    }

    private InterviewQuestion question(long id) {
        return tx.execute(s -> {
            var question = em.find(InterviewQuestion.class, id);
            if (question.getMainQuestion() != null) question.getMainQuestion().getId();
            return question;
        });
    }

    private InterviewSession session(long id) {
        return tx.execute(s -> em.find(InterviewSession.class, id));
    }

    private static Reply reply(Call call) {
        String requestId = call.body().path("requestId").asString();
        if (call.path().endsWith("/speech-syntheses")) return new Reply(200, "ID3-" + call.body().path("text").asString());
        if (call.path().endsWith("/embeddings")) {
            String vectors = String.join(",", java.util.Collections.nCopies(call.body().path("texts").size(), "[0.25,0.5]"));
            return new Reply(200, "{\"requestId\":\"%s\",\"model\":\"emb-test\",\"dimension\":2,\"vectors\":[%s]}"
                    .formatted(requestId, vectors));
        }
        if (call.path().endsWith("/experience/question-sets")) {
            String question = """
                    {"order":%d,"text":"주문 조회가 느려진 원인을 어떻게 찾으셨나요? %d","targetUnitIds":["U2"],
                     "targetCriteriaIds":["U2-C1","U2-C4"],"competencyId":null,"sourceDocumentId":1,
                     "sourceQuote":"0.4초로 줄였습니다","experienceRef":"주문","claimType":"TECHNICAL",
                     "intent":"원인 검증","hint":"지표를 말해 보세요."}""";
            return new Reply(200, "{\"requestId\":\"%s\",\"questions\":[%s,%s,%s],\"warnings\":[],\"attempts\":1}"
                    .formatted(requestId, question.formatted(1, 1), question.formatted(2, 2), question.formatted(3, 3)));
        }
        if (call.path().endsWith("/personality/question-sets")) {
            var candidates = call.body().path("bankCandidates");
            StringBuilder questions = new StringBuilder();
            // 핵심가치를 보내면 AI 서버처럼 첫 질문을 정해 둔 틀의 가치 질문으로 만든다.
            var value = call.body().path("coreValues").path(0);
            int first = 0;
            if (!value.isMissingNode()) {
                questions.append("""
                        {"order":1,"source":"GENERATED","bankQuestionId":null,"coreValueId":%s,
                         "text":"우리 회사의 핵심가치인 '%s'를 실천한 경험을 말씀해 주세요.","hint":null,
                         "targetUnitIds":["U4"],"targetCriteriaIds":["U4-C1"],"intent":"가치 정합"}"""
                        .formatted(value.path("coreValueId").isNumber() ? value.path("coreValueId").asString() : "null", value.path("name").asString()));
                first = 1;
            }
            for (int index = first; index < call.body().path("questionCount").asInt(); index++) {
                var candidate = candidates.get(candidates.size() - 1 - index);
                if (index > 0) questions.append(',');
                questions.append("""
                        {"order":%d,"source":"BANK","bankQuestionId":%d,"coreValueId":null,"text":"%s","hint":null,
                         "targetUnitIds":["U1"],"targetCriteriaIds":["U1-C1"],"intent":"협업"}"""
                        .formatted(index + 1, candidate.path("bankQuestionId").asLong(), candidate.path("text").asString()));
            }
            return new Reply(200, "{\"requestId\":\"%s\",\"questions\":[%s],\"coverage\":{\"plannedUnits\":[],\"unmeasurableUnits\":[\"U5\"]}}"
                    .formatted(requestId, questions));
        }
        if (call.path().endsWith("/personality/turn-checks")) {
            boolean situational = call.body().path("situationalMode").asBoolean();
            String followUp = situational ? "null" : """
                    {"type":"SITUATIONAL","probeId":"SITUATIONAL","targetCriterionId":null,"text":"그런 상황이라면 어떻게 하시겠어요?"}""";
            return new Reply(200, """
                    {"requestId":"%s","precheck":"NO_EXPERIENCE","star":[],"missingElements":[],
                     "recommendedAction":"%s","followUp":%s,"llm":null}""".formatted(requestId,
                    situational ? "NEXT_MAIN" : "FOLLOW_UP", followUp));
        }
        if (call.path().endsWith("/cs/turn-evaluations")) {
            return new Reply(200, """
                    {"requestId":"%s","precheck":"VALID","judgment":{"criteria":[],"keywords":null,"delivery":[],
                     "misconceptions":[],"offTopic":false},"similarity":{"value":0.9,"model":"m"},"branch":"PARTIAL",
                     "recommendedAction":"FOLLOW_UP","followUp":{"type":"SUPPLEMENT","text":"카디널리티는요?",
                     "intent":"보완","targetCriteriaIds":["U1-C1"]},"warnings":[],"llm":null}""".formatted(requestId));
        }
        return new Reply(200, """
                {"requestId":"%s","precheck":"VALID","observations":[],"missingCriteriaIds":["U2-C4"],
                 "recommendedAction":"FOLLOW_UP","followUp":{"type":"PROBE","probeId":"U2-C4",
                 "targetCriterionId":"U2-C4","text":"재발을 막으려고 한 일이 있나요?"},"llm":null}""".formatted(requestId));
    }

    private static HttpServer createProvider() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            var mapper = new ObjectMapper();
            server.createContext("/", exchange -> {
                var call = new Call(exchange.getRequestURI().getPath(),
                        exchange.getRequestHeaders().getFirst("X-Internal-Token"),
                        mapper.readTree(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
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
