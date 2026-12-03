package com.likelion.answerfit.aitoken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort.TaskUsage;
import com.likelion.answerfit.aitoken.application.port.out.UsageLedgerPort;
import com.likelion.answerfit.aitoken.application.port.out.UsageLedgerPort.HourUsage;
import com.likelion.answerfit.auth.application.port.out.AccessTokenPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.User;

// 권한 확인 테스트 포함: 지우지 않는다 (docs/testing.md)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminAiTokenIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserPort users;
    @Autowired private AccessTokenPort tokens;
    @Autowired private UsageLedgerPort ledger;
    @Autowired private org.springframework.transaction.PlatformTransactionManager transactions;

    private String admin;
    private String member;

    @BeforeEach
    void setUp() {
        var boss = users.save(User.createAdmin("boss@example.com", "운영자"));
        var someone = users.save(User.createSocial("jiwoo@kakao.com", "지우"));
        admin = "Bearer " + tokens.issue(boss.getId(), boss.getRole());
        member = "Bearer " + tokens.issue(someone.getId(), someone.getRole());
    }

    private ResultActions budget(String by, String provider, String body) throws Exception {
        return mvc.perform(put("/api/v1/admin/ai-tokens/" + provider + "/budget").header("Authorization", by)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void 관리자는_제공자별_카드와_월_예산을_보고_바꾼다() throws Exception {
        budget(admin, "anthropic", "{\"monthlyBudgetUsd\":50.25}").andExpect(status().isOk());

        mvc.perform(get("/api/v1/admin/ai-tokens?range=week").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.range").value("week"))
                .andExpect(jsonPath("$.data.usage.providers[0].requests").value(0))
                .andExpect(jsonPath("$.data.usage.days.length()").value(7))
                .andExpect(jsonPath("$.data.providers[0].label").value("Claude"))
                .andExpect(jsonPath("$.data.providers[0].budgetUsd").value(50.25))
                .andExpect(jsonPath("$.data.providers[0].connected").value(false))
                .andExpect(jsonPath("$.data.providers[0].remainingUsd").isEmpty())
                .andExpect(jsonPath("$.data.providers[1].label").value("GPT"))
                .andExpect(jsonPath("$.data.providers[1].budgetUsd").isEmpty());

        budget(admin, "anthropic", "{\"monthlyBudgetUsd\":null}").andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/ai-tokens").header("Authorization", admin))
                .andExpect(jsonPath("$.data.range").value("week"))
                .andExpect(jsonPath("$.data.providers[0].budgetUsd").isEmpty());
    }

    @Test
    void 사용량_기록은_같은_시간_제공자_작업이면_더한다() {
        var hour = Instant.parse("2026-12-15T10:00:00Z");
        ledger.add(hour, List.of(new TaskUsage("openai", "turn_check", 2, 1, 0, 200, 30)));
        ledger.add(hour, List.of(new TaskUsage("openai", "turn_check", 3, 0, 1, 100, 10),
                new TaskUsage("anthropic", "turn_check", 1, 0, 0, 50, 5)));

        assertThat(ledger.rows(hour, hour.plusSeconds(3600))).extracting(HourUsage::usage).containsExactlyInAnyOrder(
                new TaskUsage("openai", "turn_check", 5, 1, 1, 300, 40), new TaskUsage("anthropic", "turn_check", 1, 0, 0, 50, 5));
        assertThat(ledger.rows(hour.plusSeconds(3600), hour.plusSeconds(7200))).isEmpty();
    }

    @Test
    void 잘못된_값과_일반_회원은_거절한다() throws Exception {
        mvc.perform(get("/api/v1/admin/ai-tokens?range=year").header("Authorization", admin))
                .andExpect(status().isBadRequest());
        budget(admin, "openai", "{\"monthlyBudgetUsd\":-1}").andExpect(status().isBadRequest());
        budget(admin, "gemini", "{\"monthlyBudgetUsd\":1}").andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/admin/ai-tokens").header("Authorization", member)).andExpect(status().isForbidden());
        budget(member, "openai", "{\"monthlyBudgetUsd\":1}").andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/admin/ai-tokens/active-provider").header("Authorization", member)
                .contentType(MediaType.APPLICATION_JSON).content("{\"provider\":\"openai\"}")).andExpect(status().isForbidden());
        // 테스트는 AI 서버를 끄므로 키를 확인하지 못해 바꾸지 않는다.
        mvc.perform(put("/api/v1/admin/ai-tokens/active-provider").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"provider\":\"openai\"}"))
                .andExpect(status().isBadGateway());
        mvc.perform(get("/api/v1/admin/ai-tokens")).andExpect(status().isUnauthorized());
    }
    @Test
    void 누적_사용량은_재전송과_역순에도_한_번만_기록한다() {
        var hour = Instant.parse("2026-12-15T10:00:00Z");
        var first = List.of(new TaskUsage("openai", "turn_check", 3, 1, 0, 100, 20));
        var second = List.of(new TaskUsage("openai", "turn_check", 5, 2, 1, 180, 50));
        ledger.addSnapshot("boot-1", hour, first);
        ledger.addSnapshot("boot-1", hour, first);
        ledger.addSnapshot("boot-1", hour, second);
        ledger.addSnapshot("boot-1", hour, first);
        assertThat(ledger.rows(hour, hour.plusSeconds(3600))).extracting(HourUsage::usage).containsExactly(second.getFirst());
    }

    @Test
    void 제공자_누락과_null은_400이다() throws Exception {
        for (String body : List.of("{}", "{\"provider\":null}")) {
            mvc.perform(put("/api/v1/admin/ai-tokens/active-provider").header("Authorization", admin)
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        }
    }

    @Test
    void 저장이_롤백되면_같은_누적값을_다시_받아_빠짐없이_기록한다() {
        var hour = Instant.parse("2026-12-15T10:00:00Z");
        var usage = List.of(new TaskUsage("openai", "turn_check", 3, 1, 0, 100, 20));
        var tx = new org.springframework.transaction.support.TransactionTemplate(transactions);
        tx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.executeWithoutResult(status -> {
            ledger.addSnapshot("rollback-source", hour, usage);
            status.setRollbackOnly();
        });
        assertThat(ledger.rows(hour, hour.plusSeconds(3600))).isEmpty();
        ledger.addSnapshot("rollback-source", hour, usage);
        assertThat(ledger.rows(hour, hour.plusSeconds(3600))).extracting(HourUsage::usage).containsExactly(usage.getFirst());
    }

}
