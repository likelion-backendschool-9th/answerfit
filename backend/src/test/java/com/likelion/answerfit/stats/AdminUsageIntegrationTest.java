package com.likelion.answerfit.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.auth.application.port.out.AccessTokenPort;
import com.likelion.answerfit.user.application.port.in.RecordMemberActivity;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.KoreanDate;
import com.likelion.answerfit.user.domain.model.User;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 권한 확인 테스트 포함: 지우지 않는다 (docs/testing.md)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminUsageIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserPort users;
    @Autowired private AccessTokenPort tokens;
    @Autowired private NamedParameterJdbcTemplate jdbc;
    @Autowired private JsonMapper json;
    @Autowired private RecordMemberActivity activity;

    private User admin;
    private User member;

    @BeforeEach
    void setUp() {
        admin = users.save(User.createAdmin("boss@example.com", "운영자"));
        member = users.save(User.createSocial("jiwoo@example.com", "지우"));
    }

    private String bearer(User user) {
        return "Bearer " + tokens.issue(user.getId(), user.getRole());
    }

    /** 다른 테스트가 남긴 행이 있을 수 있어 오늘 값을 읽어 차이로 본다 */
    private JsonNode today() throws Exception {
        String body = mvc.perform(get("/api/v1/admin/usage?range=7").header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode days = json.readTree(body).path("data");
        assertThat(days.size()).isEqualTo(7);
        JsonNode last = days.get(6);
        assertThat(last.path("date").asString()).isEqualTo(KoreanDate.today().toString());
        return last;
    }

    private long value(JsonNode day, String field) {
        return day.path(field).asLong();
    }

    private JsonNode summary() throws Exception {
        String body = mvc.perform(get("/api/v1/admin/usage/summary?range=7").header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).path("data");
    }

    private long count(JsonNode summary, String map, String key) {
        return summary.path(map).path(key).asLong();
    }

    private long startsAt(JsonNode summary, Instant at) {
        ZonedDateTime korean = at.atZone(KoreanDate.ZONE);
        return summary.path("startsByWeekdayHour").get(korean.getDayOfWeek().getValue() - 1).get(korean.getHour()).asLong();
    }

    private void activeOn(User user, LocalDate day) {
        jdbc.update("insert into user_daily_activities (user_id, activity_date) values (:id, :day)", Map.of("id", user.getId(), "day", day));
    }

    private void interview(String status, Instant startedAt) {
        jdbc.update("""
                insert into interview_sessions (title, run_mode, company_type, status, started_at, created_at, updated_at)
                values ('면접', 'REAL', 'PRIVATE', :status, :at, :at, :at)
                """, Map.of("status", status, "at", Timestamp.from(startedAt)));
    }

    @Test
    void 관리자가_아니면_403이고_토큰이_없으면_401이며_기간은_7_30_90일만_받는다() throws Exception {
        mvc.perform(get("/api/v1/admin/usage").header("Authorization", bearer(member))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/usage")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/usage?range=10").header("Authorization", bearer(admin))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/admin/usage").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.data.length()").value(30));
    }

    @Test
    void 기간_요약도_관리자만_보고_기간은_7_30_90일만_받는다() throws Exception {
        mvc.perform(get("/api/v1/admin/usage/summary").header("Authorization", bearer(member))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/usage/summary")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/usage/summary?range=10").header("Authorization", bearer(admin))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/admin/usage/summary").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.data.startsByWeekdayHour.length()").value(7))
                .andExpect(jsonPath("$.data.startsByWeekdayHour[0].length()").value(24));
    }

    @Test
    void 기간_요약은_재방문_면접_전환_회사_유형_면접_유형_상태_시간대를_센다() throws Exception {
        JsonNode before = summary();
        User once = users.save(User.createSocial("once@example.com", "한번"));
        LocalDate today = KoreanDate.today();
        activeOn(member, today);
        activeOn(member, today.minusDays(1));
        activeOn(once, today);
        Instant now = Instant.now();
        var keys = new GeneratedKeyHolder();
        jdbc.update("""
                insert into interview_sessions (title, run_mode, company_type, status, started_at, created_at, updated_at)
                values ('면접', 'REAL', 'PUBLIC', 'ANALYSIS_FAILED', :at, :at, :at)
                """, new MapSqlParameterSource("at", Timestamp.from(now)), keys, new String[] {"id"});
        long session = keys.getKey().longValue();
        for (String[] section : new String[][] {{"1", "CS"}, {"2", "PT"}}) {
            jdbc.update("""
                    insert into interview (session_id, users_id, section_order, interview_type, question_count)
                    values (:session, :user, :order, :type, 3)
                    """, Map.of("session", session, "user", member.getId(), "order", Integer.parseInt(section[0]), "type", section[1]));
        }

        JsonNode after = summary();
        assertThat(after.path("activeMembers").asLong() - before.path("activeMembers").asLong()).isEqualTo(2);
        // 이틀 들어온 회원만 재방문이다
        assertThat(after.path("returningMembers").asLong() - before.path("returningMembers").asLong()).isEqualTo(1);
        assertThat(after.path("interviewers").asLong() - before.path("interviewers").asLong()).isEqualTo(1);
        assertThat(count(after, "companyTypes", "PUBLIC") - count(before, "companyTypes", "PUBLIC")).isEqualTo(1);
        assertThat(count(after, "statuses", "ANALYSIS_FAILED") - count(before, "statuses", "ANALYSIS_FAILED")).isEqualTo(1);
        // 한 회차의 섹션 둘을 유형마다 센다
        assertThat(count(after, "interviewTypes", "CS") - count(before, "interviewTypes", "CS")).isEqualTo(1);
        assertThat(count(after, "interviewTypes", "PT") - count(before, "interviewTypes", "PT")).isEqualTo(1);
        assertThat(startsAt(after, now) - startsAt(before, now)).isEqualTo(1);
    }

    @Test
    void 요청을_보낸_회원은_하루에_한_번만_활성으로_센다() throws Exception {
        long before = value(today(), "activeMembers");

        mvc.perform(get("/api/v1/members/me").header("Authorization", bearer(member))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/members/me").header("Authorization", bearer(member))).andExpect(status().isOk());

        assertThat(value(today(), "activeMembers")).isEqualTo(before + 1);
        assertThat(jdbc.queryForObject("select count(*) from user_daily_activities where user_id = :id",
                Map.of("id", member.getId()), Long.class)).isEqualTo(1);
    }

    @Test
    void 가입_탈퇴_면접_시작과_그중_완료를_날짜별로_센다() throws Exception {
        JsonNode before = today();
        Instant now = Instant.now();
        interview("COMPLETED", now);
        interview("IN_PROGRESS", now);
        interview("COMPLETED", now.minus(Duration.ofDays(10)));
        jdbc.update("update users set deleted_at = :at where id = :id", Map.of("at", Timestamp.from(now), "id", member.getId()));

        JsonNode after = today();
        assertThat(value(after, "interviewsStarted") - value(before, "interviewsStarted")).isEqualTo(2);
        assertThat(value(after, "interviewsCompleted") - value(before, "interviewsCompleted")).isEqualTo(1);
        assertThat(value(after, "withdrawals") - value(before, "withdrawals")).isEqualTo(1);
        // 가입은 setUp에서 이미 센 뒤라 그대로다
        assertThat(value(after, "signups")).isEqualTo(value(before, "signups")).isGreaterThanOrEqualTo(2);
        assertThat(LocalDate.parse(after.path("date").asString())).isEqualTo(KoreanDate.today());
    }

    @Test
    void 활성_기록은_오늘을_포함한_90일만_남긴다() {
        LocalDate today = KoreanDate.today();
        for (int age : new int[] {90, 89, 0}) {
            jdbc.update("insert into user_daily_activities (user_id, activity_date) values (:id, :day)",
                    Map.of("id", member.getId(), "day", today.minusDays(age)));
        }

        activity.purgeExpired();

        assertThat(jdbc.queryForList("select activity_date from user_daily_activities where user_id = :id",
                Map.of("id", member.getId()), LocalDate.class)).containsExactlyInAnyOrder(today.minusDays(89), today);
    }
}
