package com.likelion.answerfit.aitoken.application.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import com.likelion.answerfit.aitoken.application.port.in.AiTokenUseCase;
import com.likelion.answerfit.aitoken.application.port.out.BudgetPort;
import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort;
import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort.LlmStatusUnavailable;
import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort.ProviderStatus;
import com.likelion.answerfit.aitoken.application.port.out.ProviderUsagePort;
import com.likelion.answerfit.aitoken.application.port.out.ProviderUsagePort.TokenBucket;
import com.likelion.answerfit.aitoken.application.port.out.ProviderUsagePort.UsageUnavailable;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;

/**
 * 제공자별 사용 모델, 이번 달 남은 예산, 사용량 그래프. docs/backend/aitoken/token-usage.md
 * 제공자 Admin API는 분당 한 번 정도로 부르라고 안내해 결과를 5분 동안 다시 쓴다.
 */
public class AiTokenService implements AiTokenUseCase {

    static final BigDecimal MAX_BUDGET = new BigDecimal("1000000");
    private static final Duration CACHE = Duration.ofMinutes(5);
    private static final Map<String, String> LABELS = Map.of("anthropic", "Claude", "openai", "GPT");
    private static final List<String> ORDER = List.of("anthropic", "openai");

    private final Map<String, ProviderUsagePort> usages = new HashMap<>();
    private final Supplier<LlmStatusPort> statuses;
    private final BudgetPort budgets;
    private final Clock clock;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    public AiTokenService(List<ProviderUsagePort> usages, Supplier<LlmStatusPort> statuses, BudgetPort budgets, Clock clock) {
        usages.forEach(usage -> this.usages.put(usage.provider(), usage));
        this.statuses = statuses;
        this.budgets = budgets;
        this.clock = clock;
    }

    @Override
    public Overview overview(Range range) {
        Map<String, ProviderStatus> known = new HashMap<>();
        var port = statuses.get();
        if (port != null) {
            try {
                port.statuses().forEach(status -> known.put(status.provider(), status));
            } catch (LlmStatusUnavailable ignored) {
                // AI 서버가 꺼져 있어도 사용량과 예산은 보인다.
            }
        }
        Map<String, BigDecimal> budget = budgets.budgets();
        Instant now = clock.instant();
        List<ProviderView> views = new ArrayList<>();
        for (String provider : ORDER) {
            var status = known.get(provider);
            var usage = usages.get(provider);
            boolean connected = usage != null && usage.connected();
            BigDecimal spent = null;
            List<Point> series = List.of();
            boolean unavailable = false;
            if (connected) {
                try {
                    spent = cached(provider + ":cost", now, () -> usage.costUsd(monthStart(now), now));
                    series = cached(provider + ":" + range, now, () -> series(usage, range, now));
                } catch (UsageUnavailable failure) {
                    unavailable = true;
                    spent = null;
                    series = List.of();
                }
            }
            BigDecimal limit = budget.get(provider);
            views.add(new ProviderView(provider, LABELS.get(provider), status == null ? List.of() : status.models(),
                    status != null && status.outageId() != null, connected, limit, spent,
                    limit == null || spent == null ? null : limit.subtract(spent), unavailable, series));
        }
        return new Overview(range, views);
    }

    @Override
    public void changeBudget(String provider, BigDecimal monthlyBudgetUsd) {
        if (!LABELS.containsKey(provider)) throw new CustomException(ErrorCode.INVALID_INPUT, "알 수 없는 AI 제공자예요.");
        if (monthlyBudgetUsd != null && (monthlyBudgetUsd.signum() <= 0 || monthlyBudgetUsd.compareTo(MAX_BUDGET) > 0
                || monthlyBudgetUsd.stripTrailingZeros().scale() > 2)) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "월 예산은 0.01~1,000,000달러로 정해 주세요.");
        }
        budgets.save(provider, monthlyBudgetUsd);
    }

    /** 이번 달 1일 00:00(UTC). 제공자 비용이 UTC 날짜로 묶인다 */
    static Instant monthStart(Instant now) {
        return now.atOffset(ZoneOffset.UTC).withDayOfMonth(1).truncatedTo(ChronoUnit.DAYS).toInstant();
    }

    /** 빈 구간은 0으로 채운다. MONTH는 일별 30개를 3일씩 묶어 10개로 만든다 */
    static List<Point> series(ProviderUsagePort usage, Range range, Instant now) {
        boolean hourly = range == Range.DAY;
        Instant end = hourly ? now.truncatedTo(ChronoUnit.HOURS) : now.truncatedTo(ChronoUnit.DAYS).plus(1, ChronoUnit.DAYS);
        int count = switch (range) {
            case DAY -> 24;
            case WEEK -> 7;
            case MONTH -> 30;
        };
        ChronoUnit unit = hourly ? ChronoUnit.HOURS : ChronoUnit.DAYS;
        Instant start = end.minus(count, unit);
        Map<Instant, TokenBucket> found = new HashMap<>();
        usage.tokens(start, end, hourly).forEach(bucket -> found.merge(bucket.start(), bucket,
                (a, b) -> new TokenBucket(a.start(), a.inputTokens() + b.inputTokens(), a.outputTokens() + b.outputTokens())));
        int step = range == Range.MONTH ? 3 : 1;
        List<Point> points = new ArrayList<>();
        for (int index = 0; index < count; index += step) {
            Instant at = start.plus(index, unit);
            long input = 0;
            long output = 0;
            for (int offset = 0; offset < step; offset++) {
                var bucket = found.get(at.plus(offset, unit));
                if (bucket != null) {
                    input += bucket.inputTokens();
                    output += bucket.outputTokens();
                }
            }
            points.add(new Point(at, input, output));
        }
        return points;
    }

    @SuppressWarnings("unchecked")
    private <T> T cached(String key, Instant now, Supplier<T> load) {
        var hit = cache.get(key);
        if (hit != null && hit.until().isAfter(now)) return (T) hit.value();
        T value = load.get();
        cache.put(key, new Cached(value, now.plus(CACHE)));
        return value;
    }

    private record Cached(Object value, Instant until) {
    }
}
