package com.likelion.answerfit.aitoken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort.ProviderStatus;
import com.likelion.answerfit.aitoken.application.service.AiQuotaAlertService;
import com.likelion.answerfit.notification.application.port.in.NotificationEvent;
import com.likelion.answerfit.notification.domain.Notification.Kind;

class AiQuotaAlertServiceTest {

    private final AtomicReference<List<ProviderStatus>> statuses = new AtomicReference<>(List.of());
    private final List<NotificationEvent> sent = new ArrayList<>();
    private final AiQuotaAlertService alerts = new AiQuotaAlertService(statuses::get, () -> List.of(1L, 7L),
            event -> sent.add(event.get()), new TransactionTemplate(mock(PlatformTransactionManager.class)),
            Clock.fixed(Instant.parse("2026-12-02T00:00:00Z"), ZoneOffset.UTC));

    private static ProviderStatus claude(String outageId) {
        return new ProviderStatus("anthropic", List.of("claude-model"), outageId, true, true);
    }

    @Test
    void 장애가_없으면_알리지_않는다() {
        statuses.set(List.of(claude(null), new ProviderStatus("openai", List.of("gpt-model"), null, true, false)));
        assertThat(alerts.check()).isZero();
        assertThat(sent).isEmpty();
    }

    @Test
    void 같은_장애는_관리자마다_한_번만_알리고_새_장애는_다시_알린다() {
        statuses.set(List.of(claude("outage-1")));
        assertThat(alerts.check()).isEqualTo(1);
        assertThat(alerts.check()).isZero();

        assertThat(sent).extracting(NotificationEvent::recipientId).containsExactly(1L, 7L);
        assertThat(sent).allSatisfy(event -> {
            assertThat(event.kind()).isEqualTo(Kind.AI_QUOTA_EXHAUSTED);
            assertThat(event.eventId()).isEqualTo("AI_QUOTA_EXHAUSTED:anthropic:outage-1");
            assertThat(event.targetId()).isEqualTo(1L);
        });

        statuses.set(List.of(claude(null)));
        alerts.check();
        statuses.set(List.of(claude("outage-2"), new ProviderStatus("openai", List.of(), "outage-3", true, false)));
        assertThat(alerts.check()).isEqualTo(2);
        assertThat(sent).hasSize(6);
        assertThat(sent.get(5).targetId()).isEqualTo(2L);
    }
    @Test
    void 저장_실패한_장애는_다음_확인에서_다시_알린다() {
        var attempts = new java.util.concurrent.atomic.AtomicInteger();
        var retrying = new AiQuotaAlertService(() -> List.of(claude("retry")), () -> List.of(1L), event -> {
            if (attempts.incrementAndGet() == 1) throw new IllegalStateException("DB unavailable");
        }, new TransactionTemplate(mock(PlatformTransactionManager.class)), Clock.systemUTC());
        org.assertj.core.api.Assertions.assertThatThrownBy(retrying::check).isInstanceOf(IllegalStateException.class);
        assertThat(retrying.check()).isEqualTo(1);
        assertThat(attempts.get()).isEqualTo(2);
    }

    @Test
    void 알림을_꺼도_상태_동기화는_계속한다() {
        var polls = new java.util.concurrent.atomic.AtomicInteger();
        var syncing = new AiQuotaAlertService(() -> { polls.incrementAndGet(); return List.of(claude("off")); },
                () -> List.of(1L), event -> sent.add(event.get()), new TransactionTemplate(mock(PlatformTransactionManager.class)), Clock.systemUTC());
        assertThat(syncing.check(false)).isZero();
        assertThat(polls.get()).isEqualTo(1);
        assertThat(sent).isEmpty();
        assertThat(syncing.check(true)).isEqualTo(1);
    }

}
