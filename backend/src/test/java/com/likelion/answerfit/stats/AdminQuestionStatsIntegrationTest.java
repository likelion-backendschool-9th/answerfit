package com.likelion.answerfit.stats;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.auth.application.port.out.AccessTokenPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.User;

import tools.jackson.databind.json.JsonMapper;

// 권한 확인 테스트 포함: 지우지 않는다 (docs/testing.md)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Sql("/sql/answer-evaluation-h2.sql")
class AdminQuestionStatsIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserPort users;
    @Autowired private AccessTokenPort tokens;
    @Autowired private NamedParameterJdbcTemplate jdbc;
    @Autowired private JsonMapper json;

    private User admin;
    private long session;
    private short seq;

    @BeforeEach
    void setUp() {
        admin = users.save(User.createAdmin("boss@example.com", "운영자"));
        var keys = new GeneratedKeyHolder();
        jdbc.update("""
                insert into interview_sessions (title, run_mode, company_type, status, started_at, created_at, updated_at)
                values ('면접', 'REAL', 'PRIVATE', 'COMPLETED', :at, :at, :at)
                """, new MapSqlParameterSource("at", Timestamp.from(Instant.now())), keys, new String[] {"id"});
        session = keys.getKey().longValue();
    }

    private String bearer(User user) {
        return "Bearer " + tokens.issue(user.getId(), user.getRole());
    }

    private ResultActions stats(String query) throws Exception {
        return mvc.perform(get("/api/v1/admin/question-stats" + query).header("Authorization", bearer(admin)));
    }

    private long bankQuestion(String content) throws Exception {
        String body = mvc.perform(post("/api/v1/admin/questions").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"major":"PERSONALITY","content":"%s","modelAnswer":"수동 답안을 유지합니다.","keywords":[]}
                        """.formatted(content))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return Long.parseLong(json.readTree(body).path("data").path("id").asString());
    }

    /** 메인 질문 하나. score가 있으면 평가를 마친 것이다 */
    private long asked(String type, Long bankId, String rubricMeta, String precheck, Integer score, Instant at) {
        var keys = new GeneratedKeyHolder();
        jdbc.update("""
                insert into interview_questions (session_id, interview_type, seq, source, bank_question_id, question_text,
                    rubric_meta, asked_at, answered_at, answer_text, answer_precheck)
                values (:session, :type, :seq, :source, :bank, '출제 때 내용', :meta, :at, :at, '답', :precheck)
                """, new MapSqlParameterSource().addValue("session", session).addValue("type", type).addValue("seq", ++seq)
                .addValue("source", bankId == null ? "GENERATED" : "BANK").addValue("bank", bankId).addValue("meta", rubricMeta)
                .addValue("at", Timestamp.from(at)).addValue("precheck", precheck), keys, new String[] {"id"});
        long id = keys.getKey().longValue();
        if (score != null) {
            jdbc.update("""
                    insert into answer_evaluations (question_id, status, total_score, attempts, available_at, created_at, updated_at)
                    values (:id, 'DONE', :score, 1, :at, :at, :at)
                    """, new MapSqlParameterSource().addValue("id", id).addValue("score", score).addValue("at", Timestamp.from(at)));
        }
        return id;
    }

    @Test
    void 관리자가_아니면_403이고_토큰이_없으면_401이며_잘못된_조건은_400이다() throws Exception {
        User member = users.save(User.createSocial("jiwoo@example.com", "지우"));
        mvc.perform(get("/api/v1/admin/question-stats").header("Authorization", bearer(member))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/question-stats")).andExpect(status().isUnauthorized());
        stats("?kind=PT").andExpect(status().isBadRequest());
        stats("?range=10").andExpect(status().isBadRequest());
    }

    @Test
    void 문제은행_질문마다_출제_회피_평균_점수를_많이_나온_순서로_보인다() throws Exception {
        long often = bankQuestion("협업하다 갈등이 생긴 경험을 말해 주세요.");
        long once = bankQuestion("가장 크게 실패한 경험을 말해 주세요.");
        Instant now = Instant.now();
        asked("PERSONALITY", often, null, "VALID", 80, now);
        asked("PERSONALITY", often, null, "EVASIVE", 40, now);
        asked("PERSONALITY", often, null, null, null, now);
        // 녹음·인식 문제와 주제 이탈은 회피·경험 없음이 아니다
        asked("PERSONALITY", often, null, "STT_NOISE", null, now);
        asked("PERSONALITY", often, null, "OFF_TOPIC", null, now);
        asked("PERSONALITY", once, null, "VALID", 70, now);
        asked("PERSONALITY", once, null, "VALID", 10, now.minus(Duration.ofDays(10)));

        stats("?kind=PERSONALITY&range=7").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].key").value(String.valueOf(often)))
                .andExpect(jsonPath("$.data[0].code").value(String.format("Q-%04d", often)))
                .andExpect(jsonPath("$.data[0].content").value("협업하다 갈등이 생긴 경험을 말해 주세요."))
                .andExpect(jsonPath("$.data[0].asked").value(5))
                .andExpect(jsonPath("$.data[0].answered").value(5))
                .andExpect(jsonPath("$.data[0].evasive").value(1))
                .andExpect(jsonPath("$.data[0].scored").value(2))
                .andExpect(jsonPath("$.data[0].averageScore").value(60.0))
                .andExpect(jsonPath("$.data[1].asked").value(1));
    }

    @Test
    void 경험_질문은_평가_단위로_묶고_꼬리질문과_다른_유형은_뺀다() throws Exception {
        Instant now = Instant.now();
        String u2 = "{\"rubricMeta\":{\"targetUnitIds\":[\"U2\"],\"targetCriteriaIds\":[\"U2-C1\"]}}";
        long main = asked("EXPERIENCE", null, u2, "VALID", 90, now);
        asked("EXPERIENCE", null, u2, "NO_EXPERIENCE", null, now);
        asked("EXPERIENCE", null, null, "VALID", null, now);
        asked("CS", null, u2, "VALID", null, now);
        jdbc.update("""
                insert into interview_questions (session_id, interview_type, seq, source, question_text, asked_at, main_question_id)
                values (:session, 'EXPERIENCE', :seq, 'GENERATED', '꼬리', :at, :main)
                """, new MapSqlParameterSource().addValue("session", session).addValue("seq", ++seq)
                .addValue("at", Timestamp.from(now)).addValue("main", main));

        stats("?kind=EXPERIENCE&range=7").andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].key").value("U2"))
                .andExpect(jsonPath("$.data[0].code").isEmpty())
                .andExpect(jsonPath("$.data[0].asked").value(2))
                .andExpect(jsonPath("$.data[0].evasive").value(1))
                .andExpect(jsonPath("$.data[0].averageScore").value(90.0));
    }
}
