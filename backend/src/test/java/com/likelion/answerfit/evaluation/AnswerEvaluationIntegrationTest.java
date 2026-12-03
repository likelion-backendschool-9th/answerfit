package com.likelion.answerfit.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.likelion.answerfit.auth.adapter.out.token.JwtTokenAdapter;
import com.likelion.answerfit.evaluation.application.port.in.AnswerEvaluationUseCase;
import com.likelion.answerfit.evaluation.entity.AnswerEvaluation;
import com.likelion.answerfit.evaluation.entity.AnswerExperienceFit;
import com.likelion.answerfit.evaluation.entity.EvaluationStatus;
import com.likelion.answerfit.interview.entity.CompanyType;
import com.likelion.answerfit.interview.entity.Interview;
import com.likelion.answerfit.interview.entity.InterviewQuestion;
import com.likelion.answerfit.interview.entity.InterviewSession;
import com.likelion.answerfit.interview.entity.InterviewType;
import com.likelion.answerfit.interview.entity.RunMode;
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

@SpringBootTest(properties = {"answerfit.question.seed-enabled=false", "answerfit.evaluation.ai.enabled=true",
        "answerfit.evaluation.poll-delay-ms=3600000", "answerfit.evaluation.ai.token=test-token"})
@AutoConfigureMockMvc
@Sql("/sql/answer-evaluation-h2.sql")
class AnswerEvaluationIntegrationTest {

    private static final List<Call> CALLS = new CopyOnWriteArrayList<>();
    private static final AtomicReference<Function<Call, Reply>> REPLY = new AtomicReference<>();
    private static final HttpServer AI = createProvider();

    @Autowired private AnswerEvaluationUseCase evaluations;
    @Autowired private EntityManager em;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MockMvc mvc;
    @Autowired private SocialMemberUseCase users;
    @Autowired private JwtTokenAdapter tokens;
    private TransactionTemplate tx;
    private long member;

    record Call(String path, String token, JsonNode body) {}

    record Reply(int status, String body) {}

    @DynamicPropertySource
    static void provider(DynamicPropertyRegistry config) {
        config.add("answerfit.evaluation.ai.url", () -> "http://127.0.0.1:" + AI.getAddress().getPort());
    }

    @AfterAll
    static void stopProvider() {
        AI.stop(0);
    }

    @BeforeEach
    void prepare() {
        tx = new TransactionTemplate(transactions);
        CALLS.clear();
        // 다른 테스트가 남긴 분석 중 회차를 이 테스트가 처리하지 않게 한다.
        jdbc.update("update interview_sessions set status = 'COMPLETED' where status in ('ANALYZING', 'ANALYSIS_FAILED')");
        REPLY.set(call -> call.path().endsWith("/section-scores") ? new Reply(200, section(75.25)) : thread(call, 80.0, 82.0));
        String label = UUID.randomUUID().toString();
        member = users.findOrSignUp(new SocialSignupCommand(SocialProvider.KAKAO, label, label + "@example.com", true,
                "회원" + label.substring(0, 8).replace("-", ""))).id();
    }

    @Test
    void 경험_스레드를_판정해_메인과_꼬리질문에_저장하고_회차를_완료한다() {
        var ids = experience(true);

        drain();

        Call thread = CALLS.getFirst();
        assertThat(thread.path()).isEqualTo("/internal/v1/experience/thread-evaluations");
        assertThat(thread.token()).isEqualTo("test-token");
        assertThat(thread.body().at("/thread/rubricMeta/targetUnitIds/0").asString()).isEqualTo("U2");
        assertThat(thread.body().at("/thread/turns/0/precheck").asString()).isEqualTo("VALID");
        assertThat(thread.body().at("/thread/turns/1/probeId").asString()).isEqualTo("U2-C4");
        assertThat(thread.body().at("/thread/turns/1/kind").asString()).isEqualTo("FOLLOW_UP");
        assertThat(thread.body().path("hasJobDescription").asBoolean()).isFalse();
        Call section = CALLS.get(1);
        assertThat(section.path()).isEqualTo("/internal/v1/section-scores");
        assertThat(section.body().at("/threads/0/totalScore").asDouble()).isEqualTo(80.0);

        var main = evaluation(ids.main());
        var followUp = evaluation(ids.followUp());
        assertThat(main.getStatus()).isEqualTo(EvaluationStatus.DONE);
        assertThat(main.getTotalScore()).isEqualTo((short) 80);
        assertThat(main.getAccuracyScore()).isEqualTo((short) 82);
        assertThat(main.getNonverbalScore()).isNull();
        assertThat(main.getRubricVersion()).isEqualTo("v-test");
        assertThat(main.getThreadResult()).doesNotContain("requestId");
        assertThat(followUp.getStatus()).isEqualTo(EvaluationStatus.DONE);
        assertThat(followUp.getTotalScore()).isEqualTo((short) 80);
        assertThat(followUp.getOverallComment()).isEqualTo(main.getOverallComment());
        assertThat(followUp.getThreadResult()).isNull();
        assertThat(session(ids.session()).getStatus()).isEqualTo(SessionStatus.COMPLETED);
        assertThat(session(ids.session()).getTotalScore()).isEqualByComparingTo("75.25");
        assertThat(sectionOf(ids.session()).getAvgAnswerSeconds()).isEqualByComparingTo("75.0");
    }

    @Test
    void 등록_경험이_있으면_스레드_판정_뒤에_경험_적합도를_판정해_메인_질문에_저장한다() throws Exception {
        long festival = registeredExperience("축제 예매 서비스");
        long search = registeredExperience("캠퍼스 검색 개선");
        REPLY.set(call -> call.path().endsWith("/section-scores") ? new Reply(200, section(80.0))
                : call.path().endsWith("/experience-fits") ? fit(call, festival, search) : thread(call, 80.0, 82.0));
        var ids = experience(true);

        drain();

        assertThat(CALLS).extracting(Call::path).containsExactly("/internal/v1/experience/thread-evaluations",
                "/internal/v1/experience/experience-fits", "/internal/v1/section-scores");
        JsonNode body = CALLS.get(1).body();
        assertThat(body.path("experiences")).extracting(node -> node.path("title").asString())
                .containsExactlyInAnyOrder("축제 예매 서비스", "캠퍼스 검색 개선");
        assertThat(body.at("/thread/turns/1/answerText").asString()).isEqualTo("쿼리 수 테스트를 추가했습니다.");
        var saved = fitOf(ids.main());
        assertThat(saved.getUsedExperienceId()).isEqualTo(festival);
        assertThat(saved.getFitLevel()).isEqualTo("FAIR");
        assertThat(saved.getRecommendedExperienceId()).isEqualTo(search);
        assertThat(saved.getFitComment()).isEqualTo("검색 개선 경험도 잘 맞아요.");
        assertThat(saved.getMismatchComment()).isNull();
        assertThat(fitOf(ids.followUp())).isNull();
        assertThat(session(ids.session()).getStatus()).isEqualTo(SessionStatus.COMPLETED);

        mvc.perform(get("/api/v1/interviews/" + ids.session() + "/result")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.issue(member, Role.USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.result.items[0].experienceFit.level").value("FAIR"))
                .andExpect(jsonPath("$.data.result.items[0].experienceFit.usedTitle").value("축제 예매 서비스"))
                .andExpect(jsonPath("$.data.result.items[0].experienceFit.recommendedTitle").value("캠퍼스 검색 개선"))
                .andExpect(jsonPath("$.data.result.items[0].experienceFit.mismatch").value(""))
                .andExpect(jsonPath("$.data.result.items[1].experienceFit").doesNotExist());
    }

    @Test
    void 판정하는_동안_지운_경험은_비우고_경험_적합도_실패는_결과를_막지_않는다() {
        long festival = registeredExperience("축제 예매 서비스");
        REPLY.set(call -> call.path().endsWith("/section-scores") ? new Reply(200, section(80.0))
                : call.path().endsWith("/experience-fits") ? fit(call, festival, 987_654_321L) : thread(call, 80.0, 82.0));
        var deleted = experience(true);
        drain();
        var saved = fitOf(deleted.main());
        assertThat(saved.getUsedExperienceId()).isEqualTo(festival);
        assertThat(saved.getRecommendedExperienceId()).isNull();

        CALLS.clear();
        REPLY.set(call -> call.path().endsWith("/section-scores") ? new Reply(200, section(80.0))
                : call.path().endsWith("/experience-fits") ? new Reply(503, "{}") : thread(call, 80.0, 82.0));
        var failed = experience(true);
        drain();
        assertThat(CALLS).filteredOn(call -> call.path().endsWith("/experience-fits")).hasSize(1);
        assertThat(fitOf(failed.main())).isNull();
        assertThat(evaluation(failed.main()).getStatus()).isEqualTo(EvaluationStatus.DONE);
        assertThat(session(failed.session()).getStatus()).isEqualTo(SessionStatus.COMPLETED);
    }

    @Test
    void 평가_불가는_점수를_비워_두고_0점으로_바꾸지_않는다() {
        REPLY.set(call -> call.path().endsWith("/section-scores")
                ? new Reply(200, "{\"status\":\"NOT_ASSESSABLE\",\"sectionTotal\":null,\"avgAnswerScore\":null}")
                : thread(call, null, null));
        var ids = experience(true);

        drain();

        assertThat(evaluation(ids.main()).getStatus()).isEqualTo(EvaluationStatus.DONE);
        assertThat(evaluation(ids.main()).getTotalScore()).isNull();
        assertThat(evaluation(ids.followUp()).getTotalScore()).isNull();
        assertThat(session(ids.session()).getStatus()).isEqualTo(SessionStatus.COMPLETED);
        assertThat(session(ids.session()).getTotalScore()).isNull();
    }

    @Test
    void 메인_답변이_없으면_AI를_부르지_않고_평가_불가로_저장한다() {
        var ids = experience(false);

        drain();

        assertThat(CALLS).isEmpty();
        assertThat(evaluation(ids.main()).getTotalScore()).isNull();
        assertThat(evaluation(ids.main()).getOverallComment()).contains("답변이 없어");
        assertThat(session(ids.session()).getStatus()).isEqualTo(SessionStatus.COMPLETED);
    }

    @Test
    void CS_스레드는_문제은행_값과_턴_판정을_보내고_키워드를_메인에만_저장한다() {
        var ids = cs();

        drain();

        JsonNode body = CALLS.getFirst().body();
        assertThat(CALLS.getFirst().path()).isEqualTo("/internal/v1/cs/thread-feedbacks");
        assertThat(body.at("/thread/category").asString()).isNotBlank();
        assertThat(body.at("/thread/modelAnswer").asString()).isEqualTo("B+Tree로 정렬해 빠르게 찾습니다.");
        assertThat(body.at("/thread/keywords/0").asString()).isEqualTo("B+Tree");
        assertThat(body.at("/thread/turns/0/judgment/offTopic").asBoolean()).isFalse();
        assertThat(body.at("/thread/turns/0/similarity").asDouble()).isEqualTo(0.9);
        assertThat(body.at("/thread/turns/1/followUpType").asString()).isEqualTo("SUPPLEMENT");
        assertThat(evaluation(ids.main()).getMatchedKeywords()).containsExactly("B+Tree");
        assertThat(evaluation(ids.main()).getMissingKeywords()).containsExactly("카디널리티");
        assertThat(evaluation(ids.followUp()).getMatchedKeywords()).isEmpty();
        assertThat(evaluation(ids.main()).getInterviewerTip()).isEqualTo("면접관 팁");
    }

    @Test
    void 일시_오류는_간격을_두고_재시도하고_세_번_실패하면_회차를_실패로_바꾼다() {
        REPLY.set(call -> new Reply(503, "{}"));
        var ids = experience(true);

        assertThat(evaluations.runOnce()).isTrue();
        assertThat(evaluation(ids.main()).getStatus()).isEqualTo(EvaluationStatus.PENDING);
        assertThat(evaluations.runOnce()).isFalse();
        makeDue();
        evaluations.runOnce();
        makeDue();
        evaluations.runOnce();

        assertThat(CALLS).hasSize(3);
        assertThat(evaluation(ids.main()).getStatus()).isEqualTo(EvaluationStatus.FAILED);
        assertThat(evaluation(ids.main()).getErrorMessage()).doesNotContain("답변");
        assertThat(session(ids.session()).getStatus()).isEqualTo(SessionStatus.ANALYSIS_FAILED);
    }

    @Test
    void 잘못된_요청은_재시도하지_않고_바로_실패한다() {
        REPLY.set(call -> new Reply(400, "{\"code\":\"INVALID_INPUT\"}"));
        var ids = experience(true);

        evaluations.runOnce();

        assertThat(CALLS).hasSize(1);
        assertThat(session(ids.session()).getStatus()).isEqualTo(SessionStatus.ANALYSIS_FAILED);
    }

    @Test
    void 실패한_회차는_본인만_다시_분석을_요청할_수_있다() throws Exception {
        REPLY.set(call -> new Reply(400, "{}"));
        var ids = experience(true);
        evaluations.runOnce();
        String other = UUID.randomUUID().toString();
        long otherMember = users.findOrSignUp(new SocialSignupCommand(SocialProvider.KAKAO, other, other + "@example.com",
                true, "회원" + other.substring(0, 8).replace("-", ""))).id();

        mvc.perform(retry(ids.session(), otherMember)).andExpect(status().isForbidden());
        mvc.perform(retry(ids.session(), member)).andExpect(status().isAccepted());
        mvc.perform(retry(ids.session(), member)).andExpect(status().isConflict());

        assertThat(session(ids.session()).getStatus()).isEqualTo(SessionStatus.ANALYZING);
        assertThat(evaluation(ids.main()).getStatus()).isEqualTo(EvaluationStatus.PENDING);
        assertThat(evaluation(ids.main()).getAttempts()).isZero();
        REPLY.set(call -> call.path().endsWith("/section-scores") ? new Reply(200, section(75.25)) : thread(call, 80.0, 82.0));
        drain();
        assertThat(session(ids.session()).getStatus()).isEqualTo(SessionStatus.COMPLETED);
    }

    @Test
    void 섹션_점수가_일시_오류면_이번_주기를_끝내고_다음에_다시_한다() {
        var ids = experience(true);
        REPLY.set(call -> call.path().endsWith("/section-scores") ? new Reply(503, "{}") : thread(call, 80.0, 82.0));

        assertThat(evaluations.runOnce()).isTrue();
        assertThat(evaluations.runOnce()).isFalse();
        assertThat(evaluations.runOnce()).isFalse();

        assertThat(CALLS.stream().filter(call -> call.path().endsWith("/section-scores")).count()).isEqualTo(2);
        assertThat(session(ids.session()).getStatus()).isEqualTo(SessionStatus.ANALYZING);
        REPLY.set(call -> new Reply(200, section(75.25)));
        drain();
        assertThat(session(ids.session()).getStatus()).isEqualTo(SessionStatus.COMPLETED);
    }

    @Test
    void 판정_중_회차가_취소되면_늦게_온_결과를_저장하지_않는다() {
        var ids = experience(true);
        REPLY.set(call -> {
            jdbc.update("update interview_sessions set status = 'CANCELLED' where id = ?", ids.session());
            return thread(call, 80.0, 82.0);
        });

        evaluations.runOnce();

        assertThat(evaluation(ids.main()).getStatus()).isNotEqualTo(EvaluationStatus.DONE);
        assertThat(evaluation(ids.followUp()).getStatus()).isEqualTo(EvaluationStatus.PENDING);
    }

    @Test
    void 작업_중_서버가_꺼져도_기한이_지나면_다른_작업이_이어받는다() {
        var ids = experience(true);
        evaluations.runOnce();
        // 첫 작업이 판정을 받기 전에 꺼진 상황
        tx.executeWithoutResult(s -> jdbc.update("""
                update answer_evaluations set status = 'RUNNING', lease_token = 'lost', available_at = ?
                where question_id = ?""", java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(1)), ids.main()));

        evaluations.runOnce();

        assertThat(CALLS.stream().filter(call -> call.path().contains("thread")).count()).isEqualTo(2);
        assertThat(evaluation(ids.main()).getStatus()).isEqualTo(EvaluationStatus.DONE);
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder retry(long session, long memberId) {
        return post("/api/v1/interviews/" + session + "/analysis/retry")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.issue(memberId, Role.USER));
    }

    private void drain() {
        int guard = 0;
        while (evaluations.runOnce()) assertThat(++guard).isLessThan(20);
    }

    private void makeDue() {
        jdbc.update("update answer_evaluations set available_at = ? where status = 'PENDING'",
                java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(1)));
    }

    record Ids(long session, long main, long followUp) {}

    private Ids experience(boolean answered) {
        return tx.execute(s -> {
            var session = InterviewSession.builder().runMode(RunMode.PRACTICE).companyType(CompanyType.PRIVATE).build();
            em.persist(session);
            em.persist(Interview.builder().session(session).usersId(member).sectionOrder((short) 1)
                    .interviewType(InterviewType.EXPERIENCE).questionCount((short) 3).documentGroupId(999L).build());
            var main = InterviewQuestion.createGenerated(session, InterviewType.EXPERIENCE, (short) 1,
                    "주문 조회가 느려진 원인을 어떻게 찾으셨나요?", "원인 검증", null, null);
            var followUp = InterviewQuestion.createFollowUp(main, (short) 2, "재발을 막으려고 한 일이 있나요?", null, null);
            if (answered) {
                main.recordAnswer("슬로우 쿼리 로그로 N+1을 찾았습니다.", null, null, (short) 70, null);
                followUp.recordAnswer("쿼리 수 테스트를 추가했습니다.", null, null, (short) 80, null);
            }
            main.recordAiMeta(null, "{\"rubricMeta\":{\"targetUnitIds\":[\"U2\"],\"targetCriteriaIds\":[\"U2-C1\"]}}");
            followUp.recordAiMeta("VALID", "{\"probeId\":\"U2-C4\"}");
            em.persist(main);
            em.persist(followUp);
            session.startAnalyzing();
            return new Ids(session.getId(), main.getId(), followUp.getId());
        });
    }

    @Test
    void 인성_스레드는_서류_그룹의_핵심가치를_보낸다() {
        var ids = tx.execute(s -> {
            var group = com.likelion.answerfit.document.entity.DocumentGroup.builder().userId(member).name("지원 서류").build();
            em.persist(group);
            var jd = com.likelion.answerfit.document.entity.Document.createFromText(member, group,
                    com.likelion.answerfit.document.entity.DocType.JOB_DESCRIPTION, "공고", "우리는 고객에서 출발합니다.");
            em.persist(jd);
            em.persist(com.likelion.answerfit.document.entity.DocumentCompetency.builder().document(jd).name("고객 중심")
                    .description("고객에서 출발").evidence("고객에서 출발합니다").sortOrder(0)
                    .kind(com.likelion.answerfit.document.entity.CompetencyKind.CORE_VALUE).build());
            em.persist(com.likelion.answerfit.document.entity.DocumentCompetency.builder().document(jd).name("Java")
                    .description("개발").evidence("고객").sortOrder(0).build());
            var session = InterviewSession.builder().runMode(RunMode.PRACTICE).companyType(CompanyType.PRIVATE).build();
            em.persist(session);
            em.persist(Interview.builder().session(session).usersId(member).sectionOrder((short) 1)
                    .interviewType(InterviewType.PERSONALITY).questionCount((short) 3).documentGroupId(group.getId()).build());
            var main = InterviewQuestion.createGenerated(session, InterviewType.PERSONALITY, (short) 1,
                    "팀원과 의견이 달랐던 경험을 말해 주세요.", "협업", null, null);
            main.recordAnswer("근거를 모아 설득했습니다.", null, null, (short) 60, null);
            main.recordAiMeta("VALID", "{\"rubricMeta\":{\"targetUnitIds\":[\"U1\"],\"targetCriteriaIds\":[\"U1-C1\"]}}");
            em.persist(main);
            session.startAnalyzing();
            return new Ids(session.getId(), main.getId(), main.getId());
        });

        drain();

        assertThat(CALLS.getFirst().path()).isEqualTo("/internal/v1/personality/thread-evaluations");
        assertThat(CALLS.getFirst().body().path("coreValues").size()).isEqualTo(1);
        assertThat(CALLS.getFirst().body().at("/coreValues/0").asString()).isEqualTo("고객 중심");
        assertThat(session(ids.session()).getStatus()).isEqualTo(SessionStatus.COMPLETED);
    }

    private Ids cs() {
        return tx.execute(s -> {
            var category = Category.builder().major(QuestionMajor.CS).name(UUID.randomUUID().toString().substring(0, 20)).build();
            em.persist(category);
            var bank = Question.createByAdmin(QuestionMajor.CS, category, "인덱스 원리를 설명해 주세요.",
                    "B+Tree로 정렬해 빠르게 찾습니다.", null, member);
            em.persist(bank);
            em.flush();
            jdbc.update("insert into question_keywords (question_id, keyword, sort_order) values (?, 'B+Tree', 0)", bank.getId());
            var session = InterviewSession.builder().runMode(RunMode.PRACTICE).companyType(CompanyType.PRIVATE).build();
            em.persist(session);
            em.persist(Interview.builder().session(session).usersId(member).sectionOrder((short) 1)
                    .interviewType(InterviewType.CS).questionCount((short) 3).build());
            var main = InterviewQuestion.createFromBank(session, InterviewType.CS, (short) 1, bank.getId(),
                    "인덱스 원리를 설명해 주세요.", null);
            var followUp = InterviewQuestion.createFollowUp(main, (short) 2, "카디널리티가 낮으면 어떤가요?", null, null);
            main.recordAnswer("B+Tree로 정렬됩니다.", null, null, (short) 60, (short) 70);
            followUp.recordAnswer("효과가 작습니다.", null, null, (short) 30, null);
            main.recordAiMeta("VALID", "{\"judgment\":{\"criteria\":[],\"keywords\":null,\"delivery\":[],"
                    + "\"misconceptions\":[],\"offTopic\":false},\"similarity\":0.9}");
            followUp.recordAiMeta("VALID", "{\"followUpType\":\"SUPPLEMENT\"}");
            em.persist(main);
            em.persist(followUp);
            session.startAnalyzing();
            return new Ids(session.getId(), main.getId(), followUp.getId());
        });
    }

    private AnswerEvaluation evaluation(long questionId) {
        return tx.execute(s -> em.find(AnswerEvaluation.class, questionId));
    }

    private AnswerExperienceFit fitOf(long questionId) {
        return tx.execute(s -> em.find(AnswerExperienceFit.class, questionId));
    }

    private InterviewSession session(long id) {
        return tx.execute(s -> em.find(InterviewSession.class, id));
    }

    private Interview sectionOf(long sessionId) {
        return tx.execute(s -> em.createQuery("select i from Interview i where i.session.id = :id", Interview.class)
                .setParameter("id", sessionId).getSingleResult());
    }

    private Reply thread(Call call, Double total, Double job) {
        long mainId = call.body().at("/thread/mainQuestionId").asLong();
        String status = total == null ? "NOT_ASSESSABLE" : "DONE";
        String keywords = call.path().contains("/cs/")
                ? ",\"keywords\":{\"matched\":[\"B+Tree\"],\"missing\":[\"카디널리티\"],\"ratio\":50.0,\"lateMatched\":[]}" : "";
        String tip = call.path().contains("/cs/") ? "\"interviewerTip\":\"면접관 팁\"," : "";
        return new Reply(200, """
                {"requestId":"%s","mainQuestionId":%d,"rubricVersion":"v-test","status":"%s",
                 "scores":{"units":[{"unitId":"U2","points":%s}],"jobScore":%s,"basicScore":70.0,"totalScore":%s,
                   "partial":false,"zeroReason":null},
                 "feedback":{"summary":"원인을 지표로 확인했습니다.",%s"betterAnswerDirection":"순서대로 말해 보세요.",
                   "studyKeywords":["N+1"]}%s,
                 "llm":{"model":"m","promptVersion":"v1"}}
                """.formatted(call.body().path("requestId").asString(), mainId, status, job, job, total, tip, keywords));
    }

    private long registeredExperience(String title) {
        jdbc.update("insert into experiences (users_id, title, activity_type, created_at, updated_at)"
                + " values (?, ?, 'PROJECT', current_timestamp, current_timestamp)", member, title);
        return jdbc.queryForObject("select max(id) from experiences where users_id = ? and title = ?", Long.class,
                member, title);
    }

    private static Reply fit(Call call, long used, long recommended) {
        return new Reply(200, """
                {"requestId":"%s","mainQuestionId":%d,"usedExperienceId":%d,"fitLevel":"FAIR",
                 "recommendedExperienceId":%d,"fitComment":"검색 개선 경험도 잘 맞아요.","mismatchComment":"",
                 "warnings":[],"llm":{"model":"m","promptVersion":"v1"}}
                """.formatted(call.body().path("requestId").asString(), call.body().at("/thread/mainQuestionId").asLong(),
                used, recommended));
    }

    private static String section(double total) {
        return "{\"status\":\"DONE\",\"sectionTotal\":%s,\"avgAnswerScore\":%s}".formatted(total, total);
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
