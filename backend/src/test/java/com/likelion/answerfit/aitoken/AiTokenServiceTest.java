package com.likelion.answerfit.aitoken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.likelion.answerfit.aitoken.application.port.in.AiTokenUseCase.DayUsage;
import com.likelion.answerfit.aitoken.application.port.in.AiTokenUseCase.ProviderUsage;
import com.likelion.answerfit.aitoken.application.port.in.AiTokenUseCase.ProviderView;
import com.likelion.answerfit.aitoken.application.port.in.AiTokenUseCase.Range;
import com.likelion.answerfit.aitoken.application.port.in.AiTokenUseCase.TaskStat;
import com.likelion.answerfit.aitoken.application.port.out.ActiveProviderPort;
import com.likelion.answerfit.aitoken.application.port.out.BudgetPort;
import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort;
import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort.ProviderStatus;
import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort.TaskUsage;
import com.likelion.answerfit.aitoken.application.port.out.ProviderUsagePort;
import com.likelion.answerfit.aitoken.application.port.out.UsageLedgerPort;
import com.likelion.answerfit.aitoken.application.service.AiTokenService;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;

class AiTokenServiceTest {

    // 한국 시각 12월 15일 19:30
    private static final Instant NOW = Instant.parse("2026-12-15T10:30:00Z");

    /** 비용은 늘 12.50달러다 */
    static final class FakeUsage implements ProviderUsagePort {
        final String provider;
        final boolean connected;
        boolean fail;
        final List<String> calls = new ArrayList<>();

        FakeUsage(String provider, boolean connected) {
            this.provider = provider;
            this.connected = connected;
        }

        @Override public String provider() { return provider; }

        @Override public boolean connected() { return connected; }

        @Override
        public BigDecimal costUsd(Instant start, Instant end) {
            calls.add("cost " + start + " " + end);
            if (fail) throw new UsageUnavailable();
            return new BigDecimal("12.50");
        }
    }

    /** 기록에 넣은 행 중 [from, to)만 돌려준다 */
    static final class FakeLedger implements UsageLedgerPort {
        final List<HourUsage> rows = new ArrayList<>();

        @Override public void add(Instant hour, List<TaskUsage> usage) {
            usage.forEach(item -> rows.add(new HourUsage(hour, item)));
        }

        @Override public void addSnapshot(String source, Instant hour, List<TaskUsage> usage) { add(hour, usage); }

        @Override public List<HourUsage> rows(Instant from, Instant to) {
            return rows.stream().filter(row -> !row.hour().isBefore(from) && row.hour().isBefore(to)).toList();
        }
    }

    private final FakeUsage claude = new FakeUsage("anthropic", true);
    private final FakeUsage gpt = new FakeUsage("openai", false);
    private final FakeLedger ledger = new FakeLedger();
    private final Map<String, BigDecimal> budgets = new HashMap<>(Map.of("anthropic", new BigDecimal("100.00")));
    private final List<String> chosen = new ArrayList<>();
    private final ActiveProviderPort active = new ActiveProviderPort() {
        @Override public String activeProvider() { return chosen.isEmpty() ? null : chosen.getLast(); }

        @Override public void save(String provider) { chosen.add(provider); }
    };
    private int statusCalls;
    // Claude만 API 키가 있고 지금 쓰고 있다. 상태를 읽으면 AI 서버가 모아 둔 사용량이 기록에 들어간다.
    private final List<TaskUsage> pending = new ArrayList<>();
    private final LlmStatusPort statuses = () -> {
        statusCalls++;
        ledger.add(Instant.parse("2026-12-15T10:00:00Z"), List.copyOf(pending));
        pending.clear();
        return List.of(new ProviderStatus("anthropic", List.of("claude-model"), "outage", true, true),
                new ProviderStatus("openai", List.of("gpt-model"), null, false, false));
    };
    private final AiTokenService service = new AiTokenService(List.of(claude, gpt), () -> statuses, new BudgetPort() {
        @Override public Map<String, BigDecimal> budgets() { return budgets; }

        @Override public void save(String provider, BigDecimal usd) {
            if (usd == null) budgets.remove(provider); else budgets.put(provider, usd);
        }
    }, active, ledger, entry -> { }, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void 제공자별_모델_장애_키_예산에서_이번_달_비용을_뺀_남은_한도를_보인다() {
        var providers = service.overview(Range.WEEK).providers();
        assertThat(providers).extracting(ProviderView::label).containsExactly("Claude", "GPT");

        var anthropic = providers.getFirst();
        assertThat(anthropic.models()).containsExactly("claude-model");
        assertThat(anthropic.quotaExhausted()).isTrue();
        assertThat(anthropic.keyConfigured()).isTrue();
        assertThat(anthropic.active()).isTrue();
        assertThat(anthropic.spentUsd()).isEqualByComparingTo("12.50");
        assertThat(anthropic.remainingUsd()).isEqualByComparingTo("87.50");
        assertThat(claude.calls).contains("cost 2026-12-01T00:00:00Z " + NOW, "cost 2026-12-08T15:00:00Z " + NOW);

        // 관리자 키가 없으면 제공자를 부르지 않고 비용·남은 한도를 비운다.
        var openai = providers.get(1);
        assertThat(openai.connected()).isFalse();
        assertThat(openai.keyConfigured()).isFalse();
        assertThat(openai.active()).isFalse();
        assertThat((Object) openai.remainingUsd()).isNull();
        assertThat(gpt.calls).isEmpty();
    }

    @Test
    void 기간_안의_요청을_제공자_작업_한국_날짜별로_더한다() {
        // 기간 밖(8일 전)은 빠진다.
        ledger.add(Instant.parse("2026-12-07T10:00:00Z"), List.of(new TaskUsage("openai", "turn_check", 99, 0, 0, 1, 1)));
        // 12월 10일 15:00 UTC는 한국 날짜로 11일이다.
        ledger.add(Instant.parse("2026-12-10T15:00:00Z"), List.of(
                new TaskUsage("openai", "turn_check", 4, 1, 1, 400, 80),
                new TaskUsage("openai", "thread_evaluation", 1, 0, 0, 900, 300)));
        // 화면을 여는 순간 AI 서버에 쌓여 있던 사용량도 들어간다.
        pending.add(new TaskUsage("anthropic", "turn_check", 10, 2, 0, 1000, 150));

        var usage = service.overview(Range.WEEK).usage();

        assertThat(usage.providers()).containsExactly(
                new ProviderUsage("anthropic", 10, 2, 0, 1000, 150, new BigDecimal("12.50")),
                new ProviderUsage("openai", 5, 1, 1, 1300, 380, null));
        // 요청이 많은 작업이 먼저이고, 그 작업을 처리한 제공자만 있다.
        assertThat(usage.tasks()).hasSize(2);
        assertThat(usage.tasks().getFirst().task()).isEqualTo("turn_check");
        assertThat(usage.tasks().getFirst().providers()).containsExactly(
                Map.entry("anthropic", new TaskStat(10, 1000, 150)), Map.entry("openai", new TaskStat(4, 400, 80)));
        assertThat(usage.tasks().get(1).providers()).containsOnlyKeys("openai");
        // 오늘까지 7일을 빠짐없이 넣는다.
        assertThat(usage.days()).hasSize(7);
        assertThat(usage.days().getFirst().day()).isEqualTo(LocalDate.parse("2026-12-09"));
        assertThat(usage.days()).contains(new DayUsage(LocalDate.parse("2026-12-11"), Map.of("openai", 5L)),
                new DayUsage(LocalDate.parse("2026-12-15"), Map.of("anthropic", 10L)),
                new DayUsage(LocalDate.parse("2026-12-12"), Map.of()));
    }

    @Test
    void 제공자_비용은_5분_동안_다시_쓰고_실패하면_그_제공자만_비운다() {
        service.overview(Range.WEEK);
        service.overview(Range.WEEK);
        assertThat(claude.calls).hasSize(2);

        claude.fail = true;
        var failing = new AiTokenService(List.of(claude, gpt), () -> null, new BudgetPort() {
            @Override public Map<String, BigDecimal> budgets() { return Map.of(); }

            @Override public void save(String provider, BigDecimal usd) {
            }
        }, active, ledger, entry -> { }, Clock.fixed(NOW, ZoneOffset.UTC));
        var overview = failing.overview(Range.MONTH);
        var view = overview.providers().getFirst();
        assertThat(view.usageUnavailable()).isTrue();
        assertThat(view.models()).isEmpty();
        assertThat((Object) overview.usage().providers().getFirst().costUsd()).isNull();
        // AI 서버에 닿지 못하면 키를 알 수 없어 연결 안 됨으로 보이고 모델도 바꿀 수 없다.
        assertThat(view.keyConfigured()).isFalse();
        assertThatThrownBy(() -> failing.changeActiveProvider(1L, "anthropic")).isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.AI_STATUS_UNAVAILABLE);
    }

    @Test
    void API_키가_있는_제공자만_전체_기능에_쓰도록_고르고_바로_AI_서버에_보낸다() {
        service.changeActiveProvider(1L, "anthropic");
        assertThat(chosen).containsExactly("anthropic");
        assertThat(statusCalls).isEqualTo(2);

        assertThatThrownBy(() -> service.changeActiveProvider(1L, "openai")).isInstanceOf(CustomException.class)
                .hasMessageContaining("API 키가 없어");
        assertThatThrownBy(() -> service.changeActiveProvider(1L, "gemini")).isInstanceOf(CustomException.class);
        assertThat(chosen).containsExactly("anthropic");
    }

    @Test
    void 월_예산은_0점01부터_100만_달러까지_받고_null이면_지운다() {
        service.changeBudget(1L, "openai", new BigDecimal("30.5"));
        assertThat(budgets).containsEntry("openai", new BigDecimal("30.5"));
        service.changeBudget(1L, "anthropic", null);
        assertThat(budgets).doesNotContainKey("anthropic");

        assertThatThrownBy(() -> service.changeBudget(1L, "openai", BigDecimal.ZERO)).isInstanceOf(CustomException.class);
        assertThatThrownBy(() -> service.changeBudget(1L, "openai", new BigDecimal("1000000.01")))
                .isInstanceOf(CustomException.class);
        assertThatThrownBy(() -> service.changeBudget(1L, "openai", new BigDecimal("1.234"))).isInstanceOf(CustomException.class);
        assertThatThrownBy(() -> service.changeBudget(1L, "gemini", BigDecimal.ONE)).isInstanceOf(CustomException.class);
    }
    @Test
    void 주간_합계와_한국_날짜별_합계는_같은_경계다() {
        ledger.add(Instant.parse("2026-12-08T11:00:00Z"), List.of(new TaskUsage("openai", "turn_check", 10, 0, 0, 1, 1)));
        ledger.add(Instant.parse("2026-12-08T15:00:00Z"), List.of(new TaskUsage("openai", "turn_check", 3, 0, 0, 1, 1)));
        var usage = service.overview(Range.WEEK).usage();
        assertThat(usage.providers().stream().mapToLong(ProviderUsage::requests).sum()).isEqualTo(3);
        assertThat(usage.days().stream().flatMap(day -> day.requests().values().stream()).mapToLong(Long::longValue).sum()).isEqualTo(3);
    }

    @Test
    void 제공자_누락은_입력_오류다() {
        assertThatThrownBy(() -> service.changeActiveProvider(1L, null)).isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_INPUT);
        assertThatThrownBy(() -> service.changeBudget(1L, null, BigDecimal.ONE)).isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_INPUT);
    }

}
