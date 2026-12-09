package com.likelion.answerfit.aitoken.application.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import com.likelion.answerfit.aitoken.application.port.in.AiTokenUseCase;
import com.likelion.answerfit.aitoken.application.port.out.ActiveProviderPort;
import com.likelion.answerfit.aitoken.application.port.out.BudgetPort;
import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort;
import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort.LlmStatusUnavailable;
import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort.ProviderStatus;
import com.likelion.answerfit.aitoken.application.port.out.ProviderUsagePort;
import com.likelion.answerfit.aitoken.application.port.out.ProviderUsagePort.UsageUnavailable;
import com.likelion.answerfit.aitoken.application.port.out.UsageLedgerPort;
import com.likelion.answerfit.aitoken.application.port.out.UsageLedgerPort.HourUsage;
import com.likelion.answerfit.audit.application.port.in.AdminAction;
import com.likelion.answerfit.audit.application.port.in.RecordAdminAction;
import com.likelion.answerfit.global.exception.CustomException;
import org.springframework.transaction.annotation.Transactional;
import com.likelion.answerfit.global.exception.ErrorCode;

/**
 * 제공자별 사용 모델, 이번 달 남은 예산, 기간 안의 요청당 사용량. docs/backend/aitoken/token-usage.md
 * 요청 수와 토큰은 AI 서버가 센 값(UsageLedgerPort)이고, 비용만 제공자 Admin API에서 읽는다.
 * 제공자 Admin API는 분당 한 번 정도로 부르라고 안내해 결과를 5분 동안 다시 쓴다.
 */
public class AiTokenService implements AiTokenUseCase {

    static final BigDecimal MAX_BUDGET = new BigDecimal("1000000");
    private static final Duration CACHE = Duration.ofMinutes(5);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Map<String, String> LABELS = Map.of("anthropic", "Claude", "openai", "GPT");
    private static final List<String> ORDER = List.of("anthropic", "openai");

    private final Map<String, ProviderUsagePort> usages = new HashMap<>();
    private final Supplier<LlmStatusPort> statuses;
    private final BudgetPort budgets;
    private final ActiveProviderPort active;
    private final UsageLedgerPort ledger;
    private final RecordAdminAction audit;
    private final Clock clock;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    public AiTokenService(List<ProviderUsagePort> usages, Supplier<LlmStatusPort> statuses, BudgetPort budgets,
            ActiveProviderPort active, UsageLedgerPort ledger, RecordAdminAction audit, Clock clock) {
        usages.forEach(usage -> this.usages.put(usage.provider(), usage));
        this.statuses = statuses;
        this.budgets = budgets;
        this.active = active;
        this.ledger = ledger;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public Overview overview(Range range) {
        // 상태를 먼저 읽어야 AI 서버에 쌓인 사용량이 기록에 들어간 뒤 합계를 낸다.
        Map<String, ProviderStatus> known = new HashMap<>();
        var port = statuses.get();
        if (port != null) {
            try {
                port.statuses().forEach(status -> known.put(status.provider(), status));
            } catch (LlmStatusUnavailable ignored) {
                // AI 서버가 꺼져 있어도 기록된 사용량과 예산은 보인다.
            }
        }
        Map<String, BigDecimal> budget = budgets.budgets();
        Instant now = clock.instant();
        Instant from = LocalDate.ofInstant(now, SEOUL).minusDays(range.days() - 1).atStartOfDay(SEOUL).toInstant();
        List<ProviderView> views = new ArrayList<>();
        Map<String, BigDecimal> rangeCost = new HashMap<>();
        for (String provider : ORDER) {
            var status = known.get(provider);
            var usage = usages.get(provider);
            boolean connected = usage != null && usage.connected();
            BigDecimal spent = null;
            boolean unavailable = false;
            if (connected) {
                try {
                    spent = cached(provider + ":month", now, () -> usage.costUsd(monthStart(now), now));
                    rangeCost.put(provider, cached(provider + ":" + range, now, () -> usage.costUsd(from, now)));
                } catch (UsageUnavailable failure) {
                    unavailable = true;
                    spent = null;
                }
            }
            BigDecimal limit = budget.get(provider);
            views.add(new ProviderView(provider, LABELS.get(provider), status == null ? List.of() : status.models(),
                    status != null && status.outageId() != null, status != null && status.keyConfigured(),
                    status != null && status.active(), connected, limit, spent,
                    limit == null || spent == null ? null : limit.subtract(spent), unavailable));
        }
        // 지금 시간의 행까지 넣는다.
        var rows = ledger.rows(from.truncatedTo(ChronoUnit.HOURS), now.plus(1, ChronoUnit.HOURS));
        return new Overview(range, views, usage(rows, rangeCost, LocalDate.ofInstant(now, SEOUL), range.days()));
    }

    /** 제공자 합계는 두 제공자를 늘 넣고, 작업은 요청이 많은 순, 날짜는 오늘까지 days일을 빠짐없이 넣는다 */
    static Usage usage(List<HourUsage> rows, Map<String, BigDecimal> cost, LocalDate today, int days) {
        Map<String, long[]> totals = new LinkedHashMap<>();
        ORDER.forEach(provider -> totals.put(provider, new long[5]));
        Map<String, Map<String, long[]>> tasks = new HashMap<>();
        Map<LocalDate, Map<String, Long>> byDay = new TreeMap<>();
        for (int offset = days - 1; offset >= 0; offset--) byDay.put(today.minusDays(offset), new LinkedHashMap<>());
        for (var row : rows) {
            var item = row.usage();
            long[] total = totals.computeIfAbsent(item.provider(), key -> new long[5]);
            total[0] += item.requests();
            total[1] += item.retried();
            total[2] += item.failed();
            total[3] += item.inputTokens();
            total[4] += item.outputTokens();
            long[] task = tasks.computeIfAbsent(item.task(), key -> new HashMap<>())
                    .computeIfAbsent(item.provider(), key -> new long[3]);
            task[0] += item.requests();
            task[1] += item.inputTokens();
            task[2] += item.outputTokens();
            var day = byDay.get(LocalDate.ofInstant(row.hour(), SEOUL));
            if (day != null && item.requests() > 0) day.merge(item.provider(), item.requests(), Long::sum);
        }
        List<ProviderUsage> providers = new ArrayList<>();
        totals.forEach((provider, t) -> providers.add(new ProviderUsage(provider, t[0], t[1], t[2], t[3], t[4],
                cost.get(provider))));
        List<TaskUsage> taskRows = new ArrayList<>();
        tasks.forEach((task, byProvider) -> {
            Map<String, TaskStat> stats = new LinkedHashMap<>();
            ORDER.forEach(provider -> {
                long[] t = byProvider.get(provider);
                if (t != null && t[0] > 0) stats.put(provider, new TaskStat(t[0], t[1], t[2]));
            });
            if (!stats.isEmpty()) taskRows.add(new TaskUsage(task, stats));
        });
        taskRows.sort(Comparator.comparingLong(
                (TaskUsage row) -> row.providers().values().stream().mapToLong(TaskStat::requests).sum()).reversed());
        List<DayUsage> dayRows = new ArrayList<>();
        byDay.forEach((day, requests) -> dayRows.add(new DayUsage(day, requests)));
        return new Usage(providers, taskRows, dayRows);
    }

    @Override
    @Transactional
    public void changeBudget(long adminId, String provider, BigDecimal monthlyBudgetUsd) {
        if (provider == null || !LABELS.containsKey(provider)) throw new CustomException(ErrorCode.INVALID_INPUT, "알 수 없는 AI 제공자예요.");
        if (monthlyBudgetUsd != null && (monthlyBudgetUsd.signum() <= 0 || monthlyBudgetUsd.compareTo(MAX_BUDGET) > 0
                || monthlyBudgetUsd.stripTrailingZeros().scale() > 2)) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "월 예산은 0.01~1,000,000달러로 정해 주세요.");
        }
        budgets.save(provider, monthlyBudgetUsd);
        audit.record(new RecordAdminAction.Entry(adminId, AdminAction.AI_BUDGET_CHANGE, provider, LABELS.get(provider), null,
                monthlyBudgetUsd == null ? "예산 없음" : "$" + monthlyBudgetUsd.setScale(2, java.math.RoundingMode.UNNECESSARY).toPlainString()));
    }

    /** 트랜잭션 안에서 AI 서버에 알린다. 그 호출은 실패해도 무시하므로 선택과 이력은 함께 남는다 */
    @Override
    @Transactional
    public void changeActiveProvider(long adminId, String provider) {
        if (provider == null || !LABELS.containsKey(provider)) throw new CustomException(ErrorCode.INVALID_INPUT, "알 수 없는 AI 제공자예요.");
        var port = statuses.get();
        if (port == null) throw new CustomException(ErrorCode.AI_STATUS_UNAVAILABLE);
        boolean hasKey;
        try {
            hasKey = port.statuses().stream().anyMatch(status -> status.provider().equals(provider) && status.keyConfigured());
        } catch (LlmStatusUnavailable failure) {
            throw new CustomException(ErrorCode.AI_STATUS_UNAVAILABLE);
        }
        if (!hasKey) {
            throw new CustomException(ErrorCode.INVALID_INPUT, LABELS.get(provider) + "는 API 키가 없어 고를 수 없어요.");
        }
        active.save(provider);
        audit.record(new RecordAdminAction.Entry(adminId, AdminAction.AI_PROVIDER_CHANGE, provider, LABELS.get(provider), null,
                null));
        // 저장한 선택을 바로 AI 서버에 보낸다.
        try {
            port.statuses();
        } catch (LlmStatusUnavailable ignored) {
            // 알림 작업기의 다음 상태 확인 때 간다.
        }
    }

    /** 이번 달 1일 00:00(UTC). 제공자 비용이 UTC 날짜로 묶인다 */
    static Instant monthStart(Instant now) {
        return now.atOffset(ZoneOffset.UTC).withDayOfMonth(1).truncatedTo(ChronoUnit.DAYS).toInstant();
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
