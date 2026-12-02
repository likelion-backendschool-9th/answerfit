package com.likelion.answerfit.question.admin.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.likelion.answerfit.auth.adapter.out.token.JwtTokenAdapter;
import com.likelion.answerfit.question.admin.adapter.in.scheduling.QuestionAnswerWorker;
import com.likelion.answerfit.question.entity.Category;
import com.likelion.answerfit.question.entity.Question;
import com.likelion.answerfit.question.entity.QuestionMajor;
import com.likelion.answerfit.question.entity.QuestionReport;
import com.likelion.answerfit.question.entity.ReportReasonType;
import com.likelion.answerfit.question.repository.CategoryRepository;
import com.likelion.answerfit.question.repository.QuestionReportRepository;
import com.likelion.answerfit.question.repository.QuestionRepository;
import com.likelion.answerfit.user.application.port.in.SocialMemberUseCase;
import com.likelion.answerfit.user.application.port.in.SocialSignupCommand;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.SocialProvider;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {"answerfit.question.seed-enabled=false", "answerfit.question.ai.enabled=true",
        "answerfit.question.ai.poll-delay-ms=3600000", "answerfit.question.ai.token=test-token"})
@AutoConfigureMockMvc
class AdminQuestionsIntegrationTest {
    private static final String QUESTIONS = "/api/v1/admin/questions";
    private static final String REPORTS = "/api/v1/admin/question-reports";
    private static final AtomicReference<String> PROVIDER_REQUEST = new AtomicReference<>();
    private static final AtomicReference<String> PROVIDER_KEY = new AtomicReference<>();
    private static final AtomicReference<Runnable> DURING_GENERATION = new AtomicReference<>();
    private static final AtomicInteger PROVIDER_STATUS = new AtomicInteger(200);
    private static final HttpServer AI = createProvider();

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private SocialMemberUseCase users;
    @Autowired private QuestionRepository questions;
    @Autowired private CategoryRepository categories;
    @Autowired private QuestionReportRepository reports;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private JwtTokenAdapter tokens;
    @Autowired private QuestionAnswerWorker worker;
    private String token;
    private long admin;
    private long member;
    private Category category;

    @DynamicPropertySource
    static void provider(DynamicPropertyRegistry config) {
        config.add("answerfit.question.ai.url", () -> "http://127.0.0.1:" + AI.getAddress().getPort() + "/generate");
    }

    @BeforeEach
    void prepare() {
        String unique = java.util.UUID.randomUUID().toString();
        admin = createMember(unique + "-admin");
        member = createMember(unique + "-member");
        jdbc.update("update users set role = 'ADMIN' where id = ?", admin);
        token = tokens.issue(admin, Role.USER);
        category = categories.saveAndFlush(Category.builder().major(QuestionMajor.CS).name(unique).build());
    }

    @AfterAll
    static void stopProvider() {
        AI.stop(0);
    }

    @Test
    void 등록_목록_수정_삭제가_문자열_버전과_기존_HTTP_계약을_사용한다() throws Exception {
        String id = createQuestion();
        var detail = mvc.perform(auth(get(QUESTIONS).param("questionId", id)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].revision").value("0"))
                .andExpect(jsonPath("$.data.items[0].inputRevision").value("0"))
                .andExpect(jsonPath("$.data.items[0].keywords").isArray())
                .andExpect(jsonPath("$.data.items[0].author").isEmpty()).andReturn();
        String code = json.readTree(detail.getResponse().getContentAsString()).at("/data/items/0/code").stringValue();
        mvc.perform(auth(get(QUESTIONS).param("keyword", code).param("page", "50").param("pageSize", "1")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].id").value(id))
                .andExpect(jsonPath("$.data.page").value(1)).andExpect(jsonPath("$.data.totalCount").value(1));
        mvc.perform(auth(get(QUESTIONS).param("questionId", id).param("page", "1"))).andExpect(status().isBadRequest());
        mvc.perform(edit(id, "0", "\"hint\":null,\"keywords\":[\"자료구조\",\"운영체제\"]"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.revision").value("1"));
        mvc.perform(auth(get(QUESTIONS).param("questionId", id)))
                .andExpect(jsonPath("$.data.items[0].keywords[0]").value("자료구조"))
                .andExpect(jsonPath("$.data.items[0].keywords[1]").value("운영체제"))
                .andExpect(jsonPath("$.data.items[0].hint").isEmpty());
        mvc.perform(edit(id, "0", "\"content\":\"덮어쓰면 안 되는 질문입니다.\""))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-305"));
        mvc.perform(edit(id, "1", "\"source\":\"USER\",\"content\":\"권한 위조 시도입니다.\""))
                .andExpect(status().isBadRequest());
        mvc.perform(auth(delete(QUESTIONS + "/" + id))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(true));
        mvc.perform(auth(get(QUESTIONS).param("questionId", id))).andExpect(status().isNotFound());
    }

    @Test
    void 같은_버전의_두_관리자_수정_중_하나만_저장된다() throws Exception {
        String id = createQuestion();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Integer> first = concurrentEdit(id, "첫 번째 관리자가 수정한 질문입니다.", ready, go);
            Callable<Integer> second = concurrentEdit(id, "두 번째 관리자가 수정한 질문입니다.", ready, go);
            var a = executor.submit(first);
            var b = executor.submit(second);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            assertThat(List.of(a.get(12, TimeUnit.SECONDS), b.get(12, TimeUnit.SECONDS))).containsExactlyInAnyOrder(200, 409);
        }
        assertThat(questions.findById(Long.valueOf(id)).orElseThrow().getRevision()).isEqualTo(1);
    }

    @Test
    void 회원이_수정한_이후_오래된_관리자_심사는_거절되고_새_심사만_이력이_남는다() throws Exception {
        var pending = pending();
        mvc.perform(patch("/api/v1/learning/questions/{id}", pending.getId())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.issue(member, Role.USER))
                .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"회원이 다시 제출한 질문 내용입니다.\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").doesNotExist());
        mvc.perform(review(pending.getId(), "REJECT", "0", ",\"reason\":\"보완해 주세요.\""))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-305"));
        mvc.perform(review(pending.getId(), "REJECT", "1", ",\"reason\":\"보완해 주세요.\""))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.moderationId").isString());
        assertThat(jdbc.queryForObject("select count(*) from question_moderations where question_id = ?", Long.class, pending.getId())).isEqualTo(1);
    }

    @Test
    void 신고는_선택한_묶음만_처리하며_삭제된_질문의_잔여_기록을_조회하고_종료할_수_있다() throws Exception {
        String first = createQuestion();
        String other = createQuestion();
        var q = questions.findById(Long.valueOf(first)).orElseThrow();
        long anchor = report(q, member);
        long residual = report(q, admin);
        long foreign = report(questions.findById(Long.valueOf(other)).orElseThrow(), member);
        mvc.perform(handle(anchor, "DELETE", anchor, foreign)).andExpect(status().isBadRequest());
        mvc.perform(auth(get(REPORTS).param("questionId", first).param("entryPageSize", "1")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].pendingCount").value(2))
                .andExpect(jsonPath("$.data.items[0].reasonCounts.WRONG_QUESTION").value(2))
                .andExpect(jsonPath("$.data.detail.entries.length()").value(1));
        mvc.perform(handle(anchor, "DELETE", anchor)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.remainingPendingCount").value(1)).andExpect(jsonPath("$.data.deletedAt").exists());
        mvc.perform(handle(anchor, "DELETE", anchor)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-304"));
        mvc.perform(handle(residual, "DISMISS", residual)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.remainingPendingCount").value(0));
        mvc.perform(auth(get(REPORTS).param("status", "ALL"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isArray()).andExpect(jsonPath("$.data.detail").isEmpty());
        mvc.perform(auth(get(REPORTS).param("questionId", first).param("entryStatus", "DISMISSED")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.detail.entries[0].moderation.type").value("REPORT"))
                .andExpect(jsonPath("$.data.detail.entries[0].reporterId").doesNotExist());
    }

    @Test
    void 생성_작업은_실제_HTTP_요청을_보내고_현재_숨김_질문에만_결과를_반영한다() throws Exception {
        var q = pending();
        var response = mvc.perform(review(q.getId(), "APPROVE", "0", "")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.modelAnswerStatus").value("PENDING")).andReturn();
        String generation = json.readTree(response.getResponse().getContentAsString()).at("/data/generationId").stringValue();
        long reportId = report(questions.findById(q.getId()).orElseThrow(), member);
        mvc.perform(handle(reportId, "HIDE", reportId)).andExpect(status().isOk());
        worker.runNext();
        assertThat(PROVIDER_KEY.get()).isEqualTo(generation);
        assertThat(json.readTree(PROVIDER_REQUEST.get()).at("/inputRevision").longValue()).isEqualTo(1);
        mvc.perform(auth(get(QUESTIONS).param("questionId", q.getId().toString())))
                .andExpect(jsonPath("$.data.items[0].status").value("HIDDEN"))
                .andExpect(jsonPath("$.data.items[0].modelAnswerStatus").value("DONE"))
                .andExpect(jsonPath("$.data.items[0].keywords[0]").value("생성 키워드"))
                .andExpect(jsonPath("$.data.items[0].inputRevision").value("1"));
        mvc.perform(auth(patch(QUESTIONS + "/" + q.getId())).contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"RESTORE\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("APPROVED"));
        assertThat(questions.findById(q.getId()).orElseThrow().getInputRevision()).isEqualTo(1);
    }

    @Test
    void 생성_작업을_저장할_수_없으면_승인도_롤백한다() throws Exception {
        var q = pending();
        jdbc.update("""
                insert into question_answer_jobs
                    (id, question_id, input_revision, major, content, status, attempts, available_at)
                values (?, ?, 1, 'CS', '기존 작업', 'DONE', 1, current_timestamp)
                """, java.util.UUID.randomUUID().toString(), q.getId());
        mvc.perform(review(q.getId(), "APPROVE", "0", ""))
                .andExpect(status().isInternalServerError());
        var saved = questions.findById(q.getId()).orElseThrow();
        assertThat(saved.getStatus().name()).isEqualTo("PENDING");
        assertThat(saved.getReviewedBy()).isNull();
        assertThat(saved.getRevision()).isZero();
        assertThat(saved.getInputRevision()).isZero();
    }

    @Test
    void 기존_답안과_키워드를_다시_보내면_버전과_생성_작업이_유지된다() throws Exception {
        String id = createQuestion();
        mvc.perform(auth(patch(QUESTIONS + "/" + id)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"REGENERATE_ANSWER\"}")).andExpect(status().isOk());

        String sameKeywords = "\"keywords\":[\" 운영체제 \",\"자료구조\",\"자료구조\"]";
        mvc.perform(edit(id, "1", sameKeywords)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.modelAnswerStatus").value("PENDING"))
                .andExpect(jsonPath("$.data.revision").value("1"))
                .andExpect(jsonPath("$.data.inputRevision").value("1"));
        mvc.perform(edit(id, "1", "\"modelAnswer\":\"# 답안\"," + sameKeywords)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.modelAnswerStatus").value("PENDING"))
                .andExpect(jsonPath("$.data.revision").value("1"))
                .andExpect(jsonPath("$.data.inputRevision").value("1"));

        worker.runNext();
        mvc.perform(auth(get(QUESTIONS).param("questionId", id))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].modelAnswer").value("HTTP AI 답안"))
                .andExpect(jsonPath("$.data.items[0].modelAnswerStatus").value("DONE"));
    }

    @Test
    void 힌트만_바뀌면_기존_답안을_수동_확정하지_않고_이전_생성_결과를_폐기한다() throws Exception {
        String id = createQuestion();
        mvc.perform(auth(patch(QUESTIONS + "/" + id)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"REGENERATE_ANSWER\"}")).andExpect(status().isOk());

        mvc.perform(edit(id, "1", "\"hint\":\"새 힌트\",\"modelAnswer\":\"# 답안\",\"keywords\":[\"운영체제\",\"자료구조\"]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.modelAnswerStatus").value("FAILED"))
                .andExpect(jsonPath("$.data.revision").value("2"))
                .andExpect(jsonPath("$.data.inputRevision").value("2"));

        worker.runNext();
        mvc.perform(auth(get(QUESTIONS).param("questionId", id))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].modelAnswer").value("# 답안"))
                .andExpect(jsonPath("$.data.items[0].hint").value("새 힌트"))
                .andExpect(jsonPath("$.data.items[0].modelAnswerStatus").value("FAILED"));
        assertThat(jdbc.queryForObject("select status from question_answer_jobs where question_id = ?", String.class, Long.valueOf(id)))
                .isEqualTo("STALE");
    }

    @Test
    void AI_호출_도중_저장한_수동_답안을_이전_결과가_덮어쓰지_못한다() throws Exception {
        String id = createQuestion();
        mvc.perform(auth(patch(QUESTIONS + "/" + id)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"REGENERATE_ANSWER\"}")).andExpect(status().isOk());
        DURING_GENERATION.set(() -> {
            try {
                mvc.perform(edit(id, "1", "\"modelAnswer\":\"관리자가 직접 쓴 최신 답안\"")).andExpect(status().isOk());
            } catch (Exception failure) {
                throw new IllegalStateException(failure);
            }
        });
        worker.runNext();
        mvc.perform(auth(get(QUESTIONS).param("questionId", id)))
                .andExpect(jsonPath("$.data.items[0].modelAnswer").value("관리자가 직접 쓴 최신 답안"))
                .andExpect(jsonPath("$.data.items[0].modelAnswerStatus").isEmpty());
        assertThat(jdbc.queryForObject("select status from question_answer_jobs where question_id = ?", String.class, Long.valueOf(id)))
                .isEqualTo("STALE");
    }

    @Test
    void 제공자_실패는_같은_작업키로_재시도하고_상한에서_기존_답안을_보존한다() throws Exception {
        String id = createQuestion();
        var response = mvc.perform(auth(patch(QUESTIONS + "/" + id)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"REGENERATE_ANSWER\"}")).andExpect(status().isOk()).andReturn();
        String generation = json.readTree(response.getResponse().getContentAsString()).at("/data/generationId").stringValue();
        PROVIDER_STATUS.set(503);
        try {
            for (int attempt = 1; attempt <= 3; attempt++) {
                jdbc.update("update question_answer_jobs set available_at = ? where id = ?",
                        java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(1)), generation);
                worker.runNext();
                assertThat(PROVIDER_KEY.get()).isEqualTo(generation);
                assertThat(jdbc.queryForObject("select attempts from question_answer_jobs where id = ?", Integer.class, generation))
                        .isEqualTo(attempt);
            }
        } finally {
            PROVIDER_STATUS.set(200);
        }
        mvc.perform(auth(get(QUESTIONS).param("questionId", id)))
                .andExpect(jsonPath("$.data.items[0].modelAnswer").value("# 답안"))
                .andExpect(jsonPath("$.data.items[0].modelAnswerStatus").value("FAILED"));
    }

    private Callable<Integer> concurrentEdit(String id, String body, CountDownLatch ready, CountDownLatch go) {
        return () -> {
            ready.countDown();
            if (!go.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("동시 요청 시작 실패");
            return mvc.perform(edit(id, "0", "\"content\":\"" + body + "\"")).andReturn().getResponse().getStatus();
        };
    }

    private MockHttpServletRequestBuilder edit(String id, String revision, String fields) {
        return auth(patch(QUESTIONS + "/" + id)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"UPDATE\",\"expectedRevision\":\"" + revision + "\"," + fields + "}");
    }

    private MockHttpServletRequestBuilder review(long id, String decision, String revision, String extra) {
        return auth(patch(QUESTIONS + "/" + id + "/review")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"decision\":\"" + decision + "\",\"expectedRevision\":\"" + revision + "\"" + extra + "}");
    }

    private MockHttpServletRequestBuilder handle(long anchor, String action, Long... ids) {
        return auth(patch(REPORTS + "/" + anchor)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"" + action + "\",\"reason\":\"처리 사유\",\"reportIds\":"
                        + json.writeValueAsString(List.of(ids).stream().map(String::valueOf).toList()) + "}");
    }

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    @Test
    void 인성_질문에만_능력단위를_지정하고_목록에서_보여_준다() throws Exception {
        var personality = categories.saveAndFlush(Category.builder().major(QuestionMajor.PERSONALITY)
                .name(java.util.UUID.randomUUID().toString().substring(0, 20)).build());
        var response = mvc.perform(auth(post(QUESTIONS)).contentType(MediaType.APPLICATION_JSON).content("""
                {"major":"PERSONALITY","categoryId":"%d","content":"팀원과 의견이 달랐던 경험을 말해 주세요.",
                "modelAnswer":"갈등을 어떻게 풀었는지 말합니다.","hint":null,"keywords":[]}
                """.formatted(personality.getId()))).andExpect(status().isCreated()).andReturn();
        String id = json.readTree(response.getResponse().getContentAsString()).at("/data/id").stringValue();

        mvc.perform(unit(id, "\"U1\"")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rubricUnitId").value("U1"));
        mvc.perform(auth(get(QUESTIONS).param("questionId", id)))
                .andExpect(jsonPath("$.data.items[0].rubricUnitId").value("U1"));
        mvc.perform(unit(id, "\"U5\"")).andExpect(status().isBadRequest());
        mvc.perform(unit(createQuestion(), "\"U1\"")).andExpect(status().isBadRequest());
        mvc.perform(unit(id, "null")).andExpect(status().isOk());
        mvc.perform(auth(get(QUESTIONS).param("questionId", id)))
                .andExpect(jsonPath("$.data.items[0].rubricUnitId").isEmpty());
        mvc.perform(put(QUESTIONS + "/" + id + "/rubric-unit").header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokens.issue(member, Role.USER)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"unitId\":\"U1\"}")).andExpect(status().isForbidden());
    }

    private MockHttpServletRequestBuilder unit(String id, String value) {
        return auth(put(QUESTIONS + "/" + id + "/rubric-unit")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"unitId\":" + value + "}");
    }

    private String createQuestion() throws Exception {
        var response = mvc.perform(auth(post(QUESTIONS)).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"major":"CS","categoryId":"%d","content":"관리자가 등록한 면접 질문입니다.",
                        "modelAnswer":"# 답안","hint":" 힌트 ","keywords":["운영체제","자료구조"]}
                        """.formatted(category.getId()))).andExpect(status().isCreated())
                .andExpect(header().exists("Location")).andExpect(jsonPath("$.data.revision").value("0")).andReturn();
        return json.readTree(response.getResponse().getContentAsString()).at("/data/id").stringValue();
    }

    private long createMember(String label) {
        return users.findOrSignUp(new SocialSignupCommand(SocialProvider.KAKAO, label, label + "@example.com",
                true, "회원" + label.substring(0, 8).replace("-", ""))).id();
    }

    private Question pending() {
        return questions.saveAndFlush(Question.createByUser(QuestionMajor.CS, category, "사용자가 등록한 면접 질문입니다.", member));
    }

    private long report(Question question, long reporter) {
        return reports.saveAndFlush(QuestionReport.builder().question(question).reporterId(reporter)
                .reasonType(ReportReasonType.WRONG_QUESTION).reason("신고 내용").build()).getId();
    }

    private static HttpServer createProvider() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/generate", exchange -> {
                try (exchange) {
                    PROVIDER_REQUEST.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                    PROVIDER_KEY.set(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
                    if (!"test-token".equals(exchange.getRequestHeaders().getFirst("X-Internal-Token"))) {
                        exchange.sendResponseHeaders(401, -1);
                        return;
                    }
                    int status = PROVIDER_STATUS.get();
                    if (status != 200) {
                        exchange.sendResponseHeaders(status, -1);
                        return;
                    }
                    Runnable hook = DURING_GENERATION.getAndSet(null);
                    if (hook != null) hook.run();
                    byte[] body = "{\"answer\":\"HTTP AI 답안\",\"keywords\":[\"생성 키워드\"]}".getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                }
            });
            server.start();
            return server;
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
