package com.likelion.answerfit.aitoken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.likelion.answerfit.aitoken.application.port.in.AiTokenUseCase.Point;
import com.likelion.answerfit.aitoken.application.port.in.AiTokenUseCase.ProviderView;
import com.likelion.answerfit.aitoken.application.port.in.AiTokenUseCase.Range;
import com.likelion.answerfit.aitoken.application.port.out.BudgetPort;
import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort;
import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort.ProviderStatus;
import com.likelion.answerfit.aitoken.application.port.out.ProviderUsagePort;
import com.likelion.answerfit.aitoken.application.service.AiTokenService;
import com.likelion.answerfit.global.exception.CustomException;

class AiTokenServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-15T10:30:00Z");

    /** 요청한 구간의 모든 버킷에 입력 10, 출력 1 토큰을 쓴 것으로 답한다 */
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
        public List<TokenBucket> tokens(Instant start, Instant end, boolean hourly) {
            calls.add("tokens " + start + " " + end + " " + hourly);
            if (fail) throw new UsageUnavailable();
            List<TokenBucket> buckets = new ArrayList<>();
            ChronoUnit unit = hourly ? ChronoUnit.HOURS : ChronoUnit.DAYS;
            // 첫 버킷은 비워 두어 0으로 채우는지 본다.
            for (Instant at = start.plus(1, unit); at.isBefore(end); at = at.plus(1, unit)) {
                buckets.add(new TokenBucket(at, 10, 1));
            }
            return buckets;
        }

        @Override
        public BigDecimal costUsd(Instant start, Instant end) {
            calls.add("cost " + start + " " + end);
            if (fail) throw new UsageUnavailable();
            return new BigDecimal("12.50");
        }
    }

    private final FakeUsage claude = new FakeUsage("anthropic", true);
    private final FakeUsage gpt = new FakeUsage("openai", false);
    private final Map<String, BigDecimal> budgets = new HashMap<>(Map.of("anthropic", new BigDecimal("100.00")));
    private final LlmStatusPort statuses = () -> List.of(new ProviderStatus("anthropic", List.of("claude-model"), "outage"),
            new ProviderStatus("openai", List.of("gpt-model"), null));
    private final AiTokenService service = new AiTokenService(List.of(claude, gpt), () -> statuses, new BudgetPort() {
        @Override public Map<String, BigDecimal> budgets() { return budgets; }

        @Override public void save(String provider, BigDecimal usd) {
            if (usd == null) budgets.remove(provider); else budgets.put(provider, usd);
        }
    }, Clock.fixed(NOW, ZoneOffset.UTC));

    private ProviderView view(Range range, String provider) {
        return service.overview(range).providers().stream().filter(item -> item.provider().equals(provider)).findFirst()
                .orElseThrow();
    }

    @Test
    void 제공자별_모델_장애_예산에서_이번_달_비용을_뺀_남은_한도를_보인다() {
        var providers = service.overview(Range.DAY).providers();
        assertThat(providers).extracting(ProviderView::label).containsExactly("Claude", "GPT");

        var anthropic = providers.getFirst();
        assertThat(anthropic.models()).containsExactly("claude-model");
        assertThat(anthropic.quotaExhausted()).isTrue();
        assertThat(anthropic.spentUsd()).isEqualByComparingTo("12.50");
        assertThat(anthropic.remainingUsd()).isEqualByComparingTo("87.50");
        assertThat(claude.calls).contains("cost 2026-12-01T00:00:00Z " + NOW);

        // 관리자 키가 없으면 제공자를 부르지 않고 예산·남은 한도도 비운다.
        var openai = providers.get(1);
        assertThat(openai.connected()).isFalse();
        assertThat(openai.models()).containsExactly("gpt-model");
        assertThat((Object) openai.remainingUsd()).isNull();
        assertThat(openai.series()).isEmpty();
        assertThat(gpt.calls).isEmpty();
    }

    @Test
    void 하루는_최근_24시간을_시간별로_빈_구간을_0으로_채운다() {
        List<Point> series = view(Range.DAY, "anthropic").series();
        assertThat(series).hasSize(24);
        assertThat(series.getFirst()).isEqualTo(new Point(Instant.parse("2026-12-14T10:00:00Z"), 0, 0));
        assertThat(series.getLast()).isEqualTo(new Point(Instant.parse("2026-12-15T09:00:00Z"), 10, 1));
    }

    @Test
    void 일주일은_일별_7개_한_달은_3일씩_묶어_10개다() {
        assertThat(view(Range.WEEK, "anthropic").series()).hasSize(7).last()
                .isEqualTo(new Point(Instant.parse("2026-12-15T00:00:00Z"), 10, 1));
        List<Point> month = view(Range.MONTH, "anthropic").series();
        assertThat(month).hasSize(10);
        assertThat(month.getFirst()).isEqualTo(new Point(Instant.parse("2026-11-16T00:00:00Z"), 20, 2));
        assertThat(month.get(1)).isEqualTo(new Point(Instant.parse("2026-11-19T00:00:00Z"), 30, 3));
    }

    @Test
    void 제공자_조회는_5분_동안_다시_쓰고_실패하면_그_제공자만_비운다() {
        service.overview(Range.DAY);
        service.overview(Range.DAY);
        assertThat(claude.calls).hasSize(2);

        claude.fail = true;
        var failing = new AiTokenService(List.of(claude, gpt), () -> null, new BudgetPort() {
            @Override public Map<String, BigDecimal> budgets() { return Map.of(); }

            @Override public void save(String provider, BigDecimal usd) {
            }
        }, Clock.fixed(NOW, ZoneOffset.UTC));
        var view = failing.overview(Range.WEEK).providers().getFirst();
        assertThat(view.usageUnavailable()).isTrue();
        assertThat(view.series()).isEmpty();
        assertThat(view.models()).isEmpty();
    }

    @Test
    void 월_예산은_0점01부터_100만_달러까지_받고_null이면_지운다() {
        service.changeBudget("openai", new BigDecimal("30.5"));
        assertThat(budgets).containsEntry("openai", new BigDecimal("30.5"));
        service.changeBudget("anthropic", null);
        assertThat(budgets).doesNotContainKey("anthropic");

        assertThatThrownBy(() -> service.changeBudget("openai", BigDecimal.ZERO)).isInstanceOf(CustomException.class);
        assertThatThrownBy(() -> service.changeBudget("openai", new BigDecimal("1000000.01")))
                .isInstanceOf(CustomException.class);
        assertThatThrownBy(() -> service.changeBudget("openai", new BigDecimal("1.234"))).isInstanceOf(CustomException.class);
        assertThatThrownBy(() -> service.changeBudget("gemini", BigDecimal.ONE)).isInstanceOf(CustomException.class);
    }
}
