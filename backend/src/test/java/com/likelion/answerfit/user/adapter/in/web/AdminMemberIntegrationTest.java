package com.likelion.answerfit.user.adapter.in.web;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.likelion.answerfit.auth.application.port.out.AccessTokenPort;
import com.likelion.answerfit.question.entity.Category;
import com.likelion.answerfit.question.entity.Question;
import com.likelion.answerfit.question.entity.QuestionMajor;
import com.likelion.answerfit.question.repository.CategoryRepository;
import com.likelion.answerfit.question.repository.QuestionRepository;
import com.likelion.answerfit.user.application.port.out.PasswordHashPort;
import com.likelion.answerfit.user.application.port.out.SocialAccountPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.KoreanDate;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.SocialAccount;
import com.likelion.answerfit.user.domain.model.SocialProvider;
import com.likelion.answerfit.user.domain.model.User;
import com.likelion.answerfit.user.domain.model.UserStatus;

// 권한 확인 테스트 포함: 지우지 않는다 (docs/testing.md)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminMemberIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserPort users;
    @Autowired private SocialAccountPort socialAccounts;
    @Autowired private PasswordHashPort passwords;
    @Autowired private AccessTokenPort tokens;
    @Autowired private CategoryRepository categories;
    @Autowired private QuestionRepository questions;
    @Autowired private NamedParameterJdbcTemplate jdbc;

    private User admin;
    private User local;
    private User kakao;

    @BeforeEach
    void setUp() {
        admin = users.save(User.createAdmin("boss@example.com", "운영자"));
        local = users.save(User.createLocal("jiwoo@example.com", passwords.hash("password1"), "지우"));
        kakao = users.save(User.createSocial("minjun@kakao.com", "민준"));
        socialAccounts.save(SocialAccount.link(kakao.getId(), SocialProvider.KAKAO, "777", "minjun@kakao.com"));
    }

    private String bearer(User user) {
        return "Bearer " + tokens.issue(user.getId(), user.getRole());
    }

    private ResultActions suspend(User target, String releaseOn, String reason) throws Exception {
        String release = releaseOn == null ? "null" : "\"" + releaseOn + "\"";
        return mvc.perform(put("/api/v1/admin/members/" + target.getId() + "/suspension").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"releaseOn\":" + release + ",\"reason\":\"" + reason + "\"}"));
    }

    @Test
    void 관리자가_아니면_403이고_토큰이_없으면_401() throws Exception {
        mvc.perform(get("/api/v1/admin/members").header("Authorization", bearer(local))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/members")).andExpect(status().isUnauthorized());
    }

    @Test
    void 목록은_로그인_방식_가입일_등록_질문_수를_준다() throws Exception {
        Category category = categories.save(Category.builder().major(QuestionMajor.CS).name("관리자회원테스트").build());
        questions.save(Question.createByUser(QuestionMajor.CS, category, "프로세스와 스레드의 차이는?", local.getId()));
        String today = KoreanDate.today().toString();

        mvc.perform(get("/api/v1/admin/members").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[1].id").value(local.getId().toString()))
                .andExpect(jsonPath("$.data[1].provider").value("local"))
                .andExpect(jsonPath("$.data[1].joinedOn").value(today))
                .andExpect(jsonPath("$.data[1].lastSeenOn").value(today))
                .andExpect(jsonPath("$.data[1].questions").value(1))
                .andExpect(jsonPath("$.data[1].suspension").isEmpty())
                .andExpect(jsonPath("$.data[2].provider").value("kakao"));
    }

    @Test
    void 정지하면_목록에_보이고_그_회원은_서비스_API에서_사유와_해제일로_403이다() throws Exception {
        LocalDate releaseOn = KoreanDate.today().plusDays(7);

        suspend(local, releaseOn.toString(), "광고 반복 등록").andExpect(status().isOk());

        mvc.perform(get("/api/v1/admin/members").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.data[1].suspension.releaseOn").value(releaseOn.toString()))
                .andExpect(jsonPath("$.data[1].suspension.reason").value("광고 반복 등록"));
        mvc.perform(get("/api/v1/members/me").header("Authorization", bearer(local)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-110"))
                .andExpect(jsonPath("$.error.detail").value(
                        "이용이 정지된 계정이에요. " + releaseOn.getYear() + "년 " + releaseOn.getMonthValue() + "월 "
                                + releaseOn.getDayOfMonth() + "일 00:00에 풀려요. 사유: 광고 반복 등록"));
        mvc.perform(get("/api/v1/experiences").header("Authorization", bearer(local))).andExpect(status().isForbidden());
        // 로그인 API는 막지 않고, 로그인 자체가 같은 문장으로 거절된다
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"jiwoo@example.com\",\"password\":\"password1\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.detail").value(containsString("00:00에 풀려요")));
    }

    @Test
    void 영구_정지는_기간_없이_안내한다() throws Exception {
        suspend(kakao, null, "욕설").andExpect(status().isOk());

        mvc.perform(get("/api/v1/members/me").header("Authorization", bearer(kakao)))
                .andExpect(jsonPath("$.error.detail").value("이용이 정지된 계정이에요. 기간은 영구예요. 사유: 욕설"));
    }

    @Test
    void 자기_자신_이미_정지_없는_회원_지난_날짜_빈_사유는_거절한다() throws Exception {
        suspend(admin, null, "실수").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-114"));
        suspend(local, null, "사유").andExpect(status().isOk());
        suspend(local, null, "다시").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-115"));
        suspend(kakao, KoreanDate.today().toString(), "오늘").andExpect(status().isBadRequest());
        suspend(kakao, "2026/12/31", "형식").andExpect(status().isBadRequest());
        suspend(kakao, null, " ").andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/admin/members/987654321/suspension").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"releaseOn\":null,\"reason\":\"없음\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-103"));
    }

    @Test
    void 다른_관리자도_정지할_수_있다() throws Exception {
        User other = users.save(User.createAdmin("other@example.com", "다른운영자"));

        suspend(other, null, "권한 오남용").andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/members").header("Authorization", bearer(other))).andExpect(status().isForbidden());
    }

    @Test
    void 해제하면_다시_쓸_수_있고_요약의_이번_주_해제에_센다() throws Exception {
        suspend(local, null, "사유").andExpect(status().isOk());

        mvc.perform(delete("/api/v1/admin/members/" + local.getId() + "/suspension").header("Authorization", bearer(admin)))
                .andExpect(status().isOk());
        mvc.perform(delete("/api/v1/admin/members/" + local.getId() + "/suspension").header("Authorization", bearer(admin)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-116"));
        mvc.perform(get("/api/v1/members/me").header("Authorization", bearer(local))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/members/summary").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.data.releasedThisWeek").value(1))
                .andExpect(jsonPath("$.data.joinedThisWeek").value(3))
                .andExpect(jsonPath("$.data.interviewsThisMonth").value(0));
    }

    @Test
    void 풀리는_날이_지난_정지는_정지가_아니다() throws Exception {
        User expired = users.save(User.restore(local.getId(), local.getEmail(), local.getPasswordHash(), local.getNickname(),
                null, Role.USER, UserStatus.SUSPENDED, null, "지난 정지", KoreanDate.today(), null, null));

        mvc.perform(get("/api/v1/members/me").header("Authorization", bearer(expired))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/members").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.data[1].suspension").isEmpty());
        suspend(expired, null, "새 정지").andExpect(status().isOk());
    }

    @Test
    void 로그인하면_오늘_로그인에_센다() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"jiwoo@example.com\",\"password\":\"password1\"}"))
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/admin/members/summary").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.data.seenToday").value(1));
    }

    @Test
    void 정지된_회원의_로그인_시도는_오늘_로그인에_세지_않는다() throws Exception {
        suspend(local, KoreanDate.today().plusDays(7).toString(), "광고 반복 등록").andExpect(status().isOk());

        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"jiwoo@example.com\",\"password\":\"password1\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/v1/admin/members/summary").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.data.seenToday").value(0));
    }

    /** 회차 하나에 섹션 sections개를 만든다. 섹션마다 같은 회원이 연결된다 */
    private void interview(User member, String status, Instant startedAt, boolean deleted, int sections) {
        var keys = new org.springframework.jdbc.support.GeneratedKeyHolder();
        jdbc.update("""
                insert into interview_sessions (title, run_mode, company_type, status, started_at, created_at, updated_at, deleted_at)
                values ('면접', 'REAL', 'PRIVATE', :status, :at, :at, :at, :deleted)
                """, new org.springframework.jdbc.core.namedparam.MapSqlParameterSource(Map.of("status", status, "at", Timestamp.from(startedAt)))
                .addValue("deleted", deleted ? Timestamp.from(startedAt) : null), keys, new String[] {"id"});
        long sessionId = keys.getKey().longValue();
        String[] types = {"CS", "PERSONALITY", "EXPERIENCE"};
        for (int i = 0; i < sections; i++) {
            jdbc.update("""
                    insert into interview (session_id, users_id, section_order, interview_type, question_count)
                    values (:session, :user, :order, :type, 3)
                    """, Map.of("session", sessionId, "user", member.getId(), "order", i + 1, "type", types[i]));
        }
    }

    @Test
    void 면접_수는_취소_삭제를_뺀_회차_수이고_섹션이_여럿이어도_한_번이다() throws Exception {
        Instant now = Instant.now();
        interview(local, "COMPLETED", now, false, 2);
        interview(local, "ANALYZING", now, false, 1);
        interview(local, "CANCELLED", now, false, 1);
        interview(local, "COMPLETED", now, true, 1);
        interview(kakao, "COMPLETED", now.minus(java.time.Duration.ofDays(400)), false, 1);

        mvc.perform(get("/api/v1/admin/members").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.data[1].interviews").value(2))
                .andExpect(jsonPath("$.data[2].interviews").value(1))
                .andExpect(jsonPath("$.data[0].interviews").value(0));
        mvc.perform(get("/api/v1/admin/members/summary").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.data.interviewsThisMonth").value(2));
    }
}
