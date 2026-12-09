package com.likelion.answerfit.errorlog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.auth.application.port.out.AccessTokenPort;
import com.likelion.answerfit.errorlog.adapter.in.logging.ErrorLogAppender;
import com.likelion.answerfit.errorlog.application.port.out.ErrorLogStore;
import com.likelion.answerfit.errorlog.application.port.out.ErrorLogStore.Entry;
import com.likelion.answerfit.errorlog.application.service.ErrorLogService;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.User;

// 권한 확인 테스트 포함: 지우지 않는다 (docs/testing.md)
@SpringBootTest(properties = "answerfit.error-log.worker-enabled=false")
@AutoConfigureMockMvc
@Transactional
class AdminErrorLogIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-03T03:00:00Z");

    @Autowired private MockMvc mvc;
    @Autowired private UserPort users;
    @Autowired private AccessTokenPort tokens;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ErrorLogAppender appender;
    @Autowired private ErrorLogService logs;
    @Autowired private ErrorLogStore store;

    private String admin;
    private String member;

    @BeforeEach
    void setUp() {
        jdbc.update("delete from error_logs");
        appender.drain();
        var boss = users.save(User.createAdmin("boss@example.com", "운영자"));
        var someone = users.save(User.createSocial("jiwoo@kakao.com", "지우"));
        admin = "Bearer " + tokens.issue(boss.getId(), boss.getRole());
        member = "Bearer " + tokens.issue(someone.getId(), someone.getRole());
    }

    private ResultActions search(String by, String query) throws Exception {
        return mvc.perform(get("/api/v1/admin/error-logs" + query).header("Authorization", by));
    }

    private static Entry entry(String at, String source, String level, String message) {
        return new Entry(Instant.parse(at), source, level, "test.Logger", message, null, null, null);
    }

    @Test
    void 경고_이상_로그만_모으고_예외는_종류와_위치만_남긴다() throws Exception {
        var sample = LoggerFactory.getLogger("com.likelion.answerfit.sample.Service");
        sample.info("정보는 모으지 않는다");
        sample.warn("STT 실패: status={}", 503);
        sample.error("처리 실패", new IllegalStateException("지원자 답변 원문", new IllegalArgumentException("SQL 값")));
        LoggerFactory.getLogger("com.likelion.answerfit.errorlog.Self").warn("자기 로그는 모으지 않는다");

        var captured = appender.drain().stream().filter(item -> item.logger().startsWith("com.likelion.answerfit"))
                .toList();
        logs.save(captured);

        assertThat(captured).extracting(Entry::level).containsExactly("WARN", "ERROR");
        search(admin, "?level=ERROR").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCount").value(1))
                .andExpect(jsonPath("$.data.items[0].source").value("BACKEND"))
                .andExpect(jsonPath("$.data.items[0].logger").value("com.likelion.answerfit.sample.Service"))
                .andExpect(jsonPath("$.data.items[0].message").value("처리 실패"));
        String exception = captured.get(1).exception();
        assertThat(exception).startsWith("java.lang.IllegalStateException\n\tat ")
                .contains("Caused by: java.lang.IllegalArgumentException")
                .doesNotContain("지원자 답변 원문", "SQL 값");
        search(admin, "?level=WARN").andExpect(jsonPath("$.data.items[0].message").value("STT 실패: status=503"));
    }

    @Test
    void 라이브러리가_본문에_넣은_DB_값과_요청_본문은_남기지_않는다() {
        LoggerFactory.getLogger("org.hibernate.engine.jdbc.spi.SqlExceptionHelper").error(
                "ERROR: duplicate key value violates unique constraint \"users_email_key\"\n  Detail: Key (email)=(jiwoo@kakao.com) already exists.");
        LoggerFactory.getLogger("org.hibernate.engine.jdbc.spi.SqlExceptionHelper").error(
                "ERROR: new row violates check constraint \"ck\"\n  Detail: Failing row contains (1, 지원자 답변 원문).");
        LoggerFactory.getLogger("org.springframework.web.servlet.mvc.support.DefaultHandlerExceptionResolver").warn(
                "Resolved [org.springframework.http.converter.HttpMessageNotReadableException: JSON parse error: Unrecognized token '지원자']");

        var messages = appender.drain().stream().map(Entry::message).toList();

        assertThat(messages).containsExactly("ERROR: duplicate key value violates unique constraint \"users_email_key\"",
                "ERROR: new row violates check constraint \"ck\"",
                "Resolved [org.springframework.http.converter.HttpMessageNotReadableException]");
    }

    @Test
    void 수준_서버_서울_날짜로_거르고_최근_것부터_나눠_보여_준다() throws Exception {
        logs.save(List.of(entry("2026-12-01T15:00:00Z", "BACKEND", "ERROR", "12월 2일 0시(서울)"),
                entry("2026-12-02T14:59:59Z", "AI", "ERROR", "12월 2일 23시 59분(서울)"),
                entry("2026-12-02T15:00:00Z", "AI", "WARN", "12월 3일(서울)"),
                entry("2026-12-01T14:59:59Z", "AI", "ERROR", "12월 1일(서울)")));

        search(admin, "?from=2026-12-02&to=2026-12-02").andExpect(jsonPath("$.data.totalCount").value(2))
                .andExpect(jsonPath("$.data.items[0].message").value("12월 2일 23시 59분(서울)"))
                .andExpect(jsonPath("$.data.items[1].message").value("12월 2일 0시(서울)"));
        search(admin, "?source=AI&level=ERROR&page=2&pageSize=1").andExpect(jsonPath("$.data.totalCount").value(2))
                .andExpect(jsonPath("$.data.totalPages").value(2))
                .andExpect(jsonPath("$.data.items[0].message").value("12월 1일(서울)"));
        search(admin, "").andExpect(jsonPath("$.data.totalCount").value(4))
                .andExpect(jsonPath("$.data.pageSize").value(50));
    }

    @Test
    void 관리자가_아니면_볼_수_없고_잘못된_조건은_거절한다() throws Exception {
        search(member, "").andExpect(status().isForbidden());
        search(admin, "?level=INFO").andExpect(status().isBadRequest());
        search(admin, "?source=DB").andExpect(status().isBadRequest());
        search(admin, "?pageSize=101").andExpect(status().isBadRequest());
        search(admin, "?from=12-01").andExpect(status().isBadRequest());
        search(admin, "?from=2026-12-03&to=2026-12-02").andExpect(status().isBadRequest());
    }

    @Test
    void AI_서버_로그는_마지막으로_저장한_위치_뒤만_읽고_보관_기간이_지난_것은_버린다() {
        List<String> asked = new ArrayList<>();
        var clock = Clock.fixed(NOW, ZoneOffset.UTC);
        var service = new ErrorLogService(store, (bootId, after) -> {
            asked.add(bootId + ":" + after);
            return List.of(new Entry(NOW.minusSeconds(10), "AI", "WARN", "app.x", "새 로그", null, "boot-2", after + 1),
                    new Entry(NOW.minus(ErrorLogService.RETENTION).minusSeconds(1), "AI", "ERROR", "app.x", "오래됨",
                            null, "boot-2", after + 2));
        }, clock);

        assertThat(service.pullAi()).isEqualTo(1);
        assertThat(service.pullAi()).isEqualTo(1);

        assertThat(asked).containsExactly(":0", "boot-2:1");
        assertThat(store.lastAiCursor()).contains(new ErrorLogStore.AiCursor("boot-2", 2));
    }

    @Test
    void 보관_기간_14일이_지난_로그를_지운다() {
        logs.save(List.of(entry("2026-11-19T02:59:59Z", "BACKEND", "WARN", "지울 것"),
                entry("2026-11-19T03:00:00Z", "BACKEND", "WARN", "남길 것")));

        int deleted = new ErrorLogService(store, null, Clock.fixed(NOW, ZoneOffset.UTC)).purge();

        assertThat(deleted).isEqualTo(1);
        assertThat(jdbc.queryForList("select message from error_logs", String.class)).containsExactly("남길 것");
    }
}
