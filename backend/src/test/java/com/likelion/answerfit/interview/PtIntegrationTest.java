package com.likelion.answerfit.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.likelion.answerfit.auth.adapter.out.token.JwtTokenAdapter;
import com.likelion.answerfit.interview.application.port.out.InterviewAi;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.GeneratedQuestion;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.PtQuestionInput;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.PtQuestions;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.PtTask;
import com.likelion.answerfit.interview.entity.CompanyType;
import com.likelion.answerfit.interview.entity.InterviewPt;
import com.likelion.answerfit.interview.application.port.out.NewsSearch;
import com.likelion.answerfit.interview.application.port.out.NewsSearch.NewsItem;
import com.likelion.answerfit.user.application.port.in.SocialMemberUseCase;
import com.likelion.answerfit.user.application.port.in.SocialSignupCommand;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.SocialProvider;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {"answerfit.question.seed-enabled=false", "answerfit.interview.ai.enabled=true",
        "answerfit.interview.ai.url=http://127.0.0.1:9", "answerfit.ai-token.alert-enabled=false",
        "answerfit.ai-token.poll-enabled=false", "answerfit.error-log.worker-enabled=false"})
@AutoConfigureMockMvc
class PtIntegrationTest {

    private static final String KEEP = LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(7).toString();
    private static final String PT = "{\"company\":\"private\",\"mode\":\"practice\",\"type\":\"pt\",\"count\":3,\"deleteAfter\":\"" + KEEP + "\"}";
    private static final ObjectMapper JSON = new ObjectMapper();

    @MockitoBean private NewsSearch news;
    @MockitoBean private InterviewAi ai;
    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private SocialMemberUseCase users;
    @Autowired private JwtTokenAdapter tokens;
    @Autowired private PlatformTransactionManager transactions;
    private long member;

    @BeforeEach
    void prepare() throws Exception {
        member = member();
        Instant now = Instant.now();
        given(news.search(anyString(), anyInt())).willReturn(List.of(
                new NewsItem("클라우드 비용", "요약1", "a.com", "https://a.com/1", now),
                new NewsItem("생성형 AI 규제", "요약2", "b.com", "https://b.com/2", now),
                new NewsItem("반도체 수출", "요약3", "c.com", "https://c.com/3", now)));
    }

    @Test
    void PT_면접을_만들면_기사_후보_3개와_20분_뒤_준비_마감을_준다() throws Exception {
        String id = create();

        JsonNode pt = state(id);
        assertThat(pt.path("phase").asString()).isEqualTo("preparing");
        assertThat(pt.path("articles").size()).isEqualTo(3);
        assertThat(pt.path("selectedArticleId").isNull()).isTrue();
        long left = Instant.parse(pt.path("prepEndsAt").asString()).getEpochSecond()
                - Instant.parse(pt.path("serverTime").asString()).getEpochSecond();
        assertThat(left).isBetween(19 * 60L, 20 * 60L);
    }

    @Test
    void 기사를_고르기_전에는_발표를_시작하지_못하고_고른_뒤에는_6분_발표가_시작된다() throws Exception {
        String id = create();
        call(post(base(id) + "/presentation"), member).andExpect(status().isConflict());

        String article = state(id).path("articles").get(1).path("id").asString();
        call(post(base(id) + "/article").contentType(MediaType.APPLICATION_JSON).content("{\"articleId\":\"" + article + "\"}"), member)
                .andExpect(status().isOk());
        call(post(base(id) + "/article").contentType(MediaType.APPLICATION_JSON).content("{\"articleId\":\"" + article + "\"}"), member)
                .andExpect(status().isConflict());

        call(post(base(id) + "/presentation"), member).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.phase").value("presenting"))
                .andExpect(jsonPath("$.data.selectedArticleId").value(article));
        JsonNode pt = state(id);
        long length = Instant.parse(pt.path("presentationEndsAt").asString()).getEpochSecond()
                - Instant.parse(pt.path("serverTime").asString()).getEpochSecond();
        assertThat(length).isBetween(5 * 60L, 6 * 60L);
    }

    @Test
    void 다른_회차의_기사는_고를_수_없다() throws Exception {
        String other = create();
        String otherArticle = state(other).path("articles").get(0).path("id").asString();
        String id = create();

        call(post(base(id) + "/article").contentType(MediaType.APPLICATION_JSON).content("{\"articleId\":\"" + otherArticle + "\"}"), member)
                .andExpect(status().isBadRequest());
    }

    @Test
    void 메모를_저장하고_다시_읽으며_5000자를_넘으면_400이다() throws Exception {
        String id = create();
        call(put(base(id) + "/memo").contentType(MediaType.APPLICATION_JSON).content("{\"memo\":\"도입 배경\"}"), member)
                .andExpect(status().isNoContent());
        assertThat(state(id).path("memo").asString()).isEqualTo("도입 배경");

        call(put(base(id) + "/memo").contentType(MediaType.APPLICATION_JSON)
                .content("{\"memo\":\"" + "가".repeat(5001) + "\"}"), member).andExpect(status().isBadRequest());
    }

    @Test
    void 면접_종료가_회차를_잡고_있는_동안_온_메모는_종료를_기다렸다가_409가_된다() throws Exception {
        String id = create();
        var waiting = Executors.newSingleThreadExecutor();
        try {
            Future<Integer> memo = new TransactionTemplate(transactions).execute(status -> {
                // 종료처럼 회차를 잠그고 분석 중으로 바꾼 뒤, 커밋 전에 메모 요청을 보낸다.
                jdbc.queryForObject("select status from interview_sessions where id = ? for update", String.class, Long.parseLong(id));
                jdbc.update("update interview_sessions set status = 'ANALYZING' where id = ?", Long.parseLong(id));
                Future<Integer> request = waiting.submit(() -> call(put(base(id) + "/memo")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"memo\":\"늦은 메모\"}"), member)
                        .andReturn().getResponse().getStatus());
                try {
                    Thread.sleep(300);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return request;
            });

            assertThat(memo.get(10, TimeUnit.SECONDS)).isEqualTo(409);
            assertThat(jdbc.queryForObject("select memo from interview_pt where session_id = ?", String.class,
                    Long.parseLong(id))).isNull();
        } finally {
            waiting.shutdownNow();
        }
    }

    @Test
    void 다른_회원의_PT는_조회_404_변경_403이다() throws Exception {
        String id = create();
        long stranger = member();

        call(get(base(id)), stranger).andExpect(status().isNotFound());
        call(put(base(id) + "/memo").contentType(MediaType.APPLICATION_JSON).content("{\"memo\":\"x\"}"), stranger)
                .andExpect(status().isForbidden());
        call(post(base(id) + "/presentation"), stranger).andExpect(status().isForbidden());
    }

    @Test
    void 기사를_가져오지_못하면_회차를_만들지_않고_한도도_쓰지_않는다() throws Exception {
        given(news.search(anyString(), anyInt())).willThrow(new NewsSearch.Unavailable("down"));
        Integer before = sessions();

        call(post("/api/v1/interviews").contentType(MediaType.APPLICATION_JSON).content(PT), member)
                .andExpect(status().isServiceUnavailable());
        assertThat(sessions()).isEqualTo(before);
    }

    @Test
    void PT는_다른_유형과_묶어_만들지_않는다() throws Exception {
        for (String company : List.of("private", "public")) {
            String body = "{\"company\":\"" + company + "\",\"mode\":\"real\",\"sections\":[{\"type\":\"pt\",\"count\":3},"
                    + "{\"type\":\"cs\",\"count\":3}],\"deleteAfter\":\"" + KEEP + "\"}";
            call(post("/api/v1/interviews").contentType(MediaType.APPLICATION_JSON).content(body), member)
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void 공기업_PT는_NCS_과제_후보_3개를_보여_주고_고른_과제로_질의응답_질문을_만든다() throws Exception {
        given(ai.publicPtTasks(anyString())).willReturn(List.of(
                new PtTask("PT-ITO-02", "정보기술운영", "하둡 도입 보고", "지시2", "배경2", "none"),
                new PtTask("PT-ITO-03", "정보기술운영", "CDC 검토", "지시3", "배경3", "none"),
                new PtTask("PT-ITD-04", "정보기술개발", "Stack 구현", "지시4", "배경4", "code")));
        String id = create(PT.replace("private", "public"));

        JsonNode pt = state(id);
        assertThat(pt.path("articles").size()).isEqualTo(3);
        JsonNode picked = pt.path("articles").get(0);
        assertThat(picked.path("taskId").asString()).startsWith("PT-IT");
        assertThat(picked.path("url").isNull()).isTrue();
        assertThat(picked.path("background").asString()).startsWith("배경");
        verify(news, never()).search(anyString(), anyInt());

        long presentation = questions(id).get(0);
        assertThat(questionText(presentation)).isEqualTo(InterviewPt.PUBLIC_PRESENTATION_TEXT);
        call(post(base(id) + "/article").contentType(MediaType.APPLICATION_JSON)
                .content("{\"articleId\":\"" + picked.path("id").asString() + "\"}"), member).andExpect(status().isOk());
        call(put(base(id) + "/memo").contentType(MediaType.APPLICATION_JSON).content("{\"memo\":\"int pop()\"}"), member);
        call(post(base(id) + "/presentation"), member).andExpect(status().isOk());
        given(ai.generatePtQuestions(any())).willReturn(generated("지연은 어떻게 맞추나요?"));

        answer(id, presentation, "{\"seconds\":280,\"transcript\":\"CDC로 변경분만 복제합니다\"}").andExpect(status().isOk());

        var sent = ArgumentCaptor.forClass(PtQuestionInput.class);
        verify(ai).generatePtQuestions(sent.capture());
        assertThat(sent.getValue()).extracting(PtQuestionInput::companyType, PtQuestionInput::taskId,
                PtQuestionInput::articleTitle, PtQuestionInput::memo, PtQuestionInput::presentationSeconds)
                .containsExactly(CompanyType.PUBLIC, picked.path("taskId").asString(), picked.path("title").asString(),
                        "int pop()", 280);
        assertThat(state(id).path("phase").asString()).isEqualTo("qna");
    }

    @Test
    void 공기업_과제를_가져오지_못하면_회차를_만들지_않는다() throws Exception {
        given(ai.publicPtTasks(anyString())).willThrow(new InterviewAi.AiFailure("down"));
        Integer before = sessions();

        call(post("/api/v1/interviews").contentType(MediaType.APPLICATION_JSON).content(PT.replace("private", "public")), member)
                .andExpect(status().isServiceUnavailable());
        assertThat(sessions()).isEqualTo(before);
        // 공기업은 뉴스 기사로 대신하지 않는다.
        verify(news, never()).search(anyString(), anyInt());
    }

    @Test
    void 발표를_마치면_기사_발표_메모로_질의응답_질문을_만들고_질의응답에는_꼬리질문이_없다() throws Exception {
        String id = create();
        long presentation = questions(id).get(0);
        answer(id, presentation, "{\"seconds\":10,\"transcript\":\"이른 발표\"}").andExpect(status().isConflict());

        JsonNode picked = state(id).path("articles").get(0);
        String article = picked.path("id").asString();
        call(post(base(id) + "/article").contentType(MediaType.APPLICATION_JSON).content("{\"articleId\":\"" + article + "\"}"), member);
        call(put(base(id) + "/memo").contentType(MediaType.APPLICATION_JSON).content("{\"memo\":\"비용 비교\"}"), member);
        call(post(base(id) + "/presentation"), member).andExpect(status().isOk());
        given(ai.generatePtQuestions(any())).willReturn(generated("왜 이 방식을 골랐나요?", "비용은 어떻게 줄이나요?",
                "위험은 무엇인가요?"));

        answer(id, presentation, "{\"seconds\":300,\"transcript\":\"클라우드 비용을 줄이는 방안을 제안합니다\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.followUp").doesNotExist());

        var sent = ArgumentCaptor.forClass(PtQuestionInput.class);
        verify(ai).generatePtQuestions(sent.capture());
        assertThat(sent.getValue()).extracting(PtQuestionInput::articleTitle, PtQuestionInput::articlePress,
                PtQuestionInput::presentation, PtQuestionInput::memo, PtQuestionInput::questionCount)
                .containsExactly(picked.path("title").asString(), picked.path("press").asString(),
                        "클라우드 비용을 줄이는 방안을 제안합니다", "비용 비교", 3);
        assertThat(state(id).path("phase").asString()).isEqualTo("qna");
        List<Long> all = questions(id);
        assertThat(all).hasSize(4);
        call(get("/api/v1/interviews/" + id), member).andExpect(jsonPath("$.data.questions[0].category").value("PT 발표"))
                .andExpect(jsonPath("$.data.questions[1].category").value("PT 질의응답"));
        // 발표와 질의응답을 한 스레드로 판정하도록 질의응답은 발표의 꼬리질문이고, 발표에 판정 목표를 둔다.
        assertThat(jdbc.queryForList("select main_question_id from interview_questions where id in (?, ?, ?)", Long.class,
                all.get(1), all.get(2), all.get(3))).containsOnly(presentation);
        assertThat(jdbc.queryForObject("select rubric_meta from interview_questions where id = ?", String.class,
                presentation)).contains("\"targetCriteriaIds\":[\"U1-C1\"]");

        answer(id, all.get(1), "{\"seconds\":40,\"transcript\":\"비용 때문입니다\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.followUp").doesNotExist());
        verify(ai, never()).checkTurn(any());
    }

    @Test
    void 질문_생성이_실패하면_502이고_같은_답을_다시_보내면_다시_만든다() throws Exception {
        String id = create();
        long presentation = questions(id).get(0);
        assertThat(questionText(presentation)).isEqualTo(InterviewPt.PRESENTATION_TEXT);
        String article = state(id).path("articles").get(0).path("id").asString();
        call(post(base(id) + "/article").contentType(MediaType.APPLICATION_JSON).content("{\"articleId\":\"" + article + "\"}"), member);
        call(post(base(id) + "/presentation"), member);
        given(ai.generatePtQuestions(any())).willThrow(new InterviewAi.AiFailure("down", true))
                .willReturn(generated("다음 단계는?"));

        answer(id, presentation, "{\"seconds\":300,\"transcript\":\"발표\"}").andExpect(status().isBadGateway());
        assertThat(state(id).path("phase").asString()).isEqualTo("presenting");

        answer(id, presentation, "{\"seconds\":300,\"transcript\":\"발표\"}").andExpect(status().isOk());
        assertThat(state(id).path("phase").asString()).isEqualTo("qna");
        assertThat(questions(id)).hasSize(2);
    }

    private static PtQuestions generated(String... texts) {
        List<GeneratedQuestion> questions = Arrays.stream(texts).map(text -> {
            var meta = JsonNodeFactory.instance.objectNode();
            meta.putObject("rubricMeta").putArray("targetUnitIds").add("U2");
            return new GeneratedQuestion(text, null, null, null, meta);
        }).toList();
        var presentation = JsonNodeFactory.instance.objectNode();
        var target = presentation.putObject("rubricMeta");
        target.putArray("targetUnitIds").add("U1");
        target.putArray("targetCriteriaIds").add("U1-C1");
        return new PtQuestions(questions, presentation);
    }

    private ResultActions answer(String id, long question, String body) throws Exception {
        return call(post("/api/v1/interviews/" + id + "/questions/" + question + "/answer")
                .contentType(MediaType.APPLICATION_JSON).content(body), member);
    }

    private String questionText(long questionId) {
        return jdbc.queryForObject("select question_text from interview_questions where id = ?", String.class, questionId);
    }

    private List<Long> questions(String id) throws Exception {
        String response = call(get("/api/v1/interviews/" + id), member).andReturn().getResponse().getContentAsString();
        return JSON.readTree(response).at("/data/questions").valueStream()
                .map(question -> Long.parseLong(question.path("id").asString())).toList();
    }

    private Integer sessions() {
        return jdbc.queryForObject("select count(*) from interview_pt", Integer.class);
    }

    private String create() throws Exception {
        return create(PT);
    }

    private String create(String setup) throws Exception {
        String response = call(post("/api/v1/interviews").contentType(MediaType.APPLICATION_JSON).content(setup), member)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(response).at("/data/id").asString();
    }

    private JsonNode state(String id) throws Exception {
        String response = call(get(base(id)), member).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString();
        return JSON.readTree(response).path("data");
    }

    private static String base(String id) {
        return "/api/v1/interviews/" + id + "/pt";
    }

    private ResultActions call(MockHttpServletRequestBuilder request, long memberId) throws Exception {
        return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.issue(memberId, Role.USER)));
    }

    private long member() {
        String label = UUID.randomUUID().toString();
        return users.findOrSignUp(new SocialSignupCommand(SocialProvider.KAKAO, label, label + "@example.com", true,
                "회원" + label.substring(0, 8).replace("-", ""))).id();
    }
}
