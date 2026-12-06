package com.likelion.answerfit.aitoken.adapter.config;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.likelion.answerfit.aitoken.adapter.in.scheduling.AiQuotaAlertWorker;
import com.likelion.answerfit.aitoken.adapter.out.ai.AnthropicAdminUsage;
import com.likelion.answerfit.aitoken.adapter.out.ai.HttpLlmStatus;
import com.likelion.answerfit.aitoken.adapter.out.ai.OpenAiAdminUsage;
import com.likelion.answerfit.aitoken.application.port.in.AiTokenUseCase;
import com.likelion.answerfit.aitoken.application.port.out.ActiveProviderPort;
import com.likelion.answerfit.aitoken.application.port.out.AdminRecipientsPort;
import com.likelion.answerfit.aitoken.application.port.out.BudgetPort;
import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort;
import com.likelion.answerfit.aitoken.application.port.out.UsageLedgerPort;
import com.likelion.answerfit.aitoken.application.service.AiQuotaAlertService;
import com.likelion.answerfit.aitoken.application.service.AiTokenService;
import com.likelion.answerfit.audit.application.port.in.RecordAdminAction;
import com.likelion.answerfit.notification.application.port.in.PublishNotificationEvent;

import tools.jackson.databind.json.JsonMapper;

/** 제공자 상태와 알림은 면접 진행과 같은 AI 서버 설정(answerfit.interview.ai.*)을 쓴다. */
@Configuration(proxyBeanMethods = false)
class AiTokenConfiguration {

    /** 관리자 키는 서버 환경 변수로만 받는다. 비어 있으면 그 제공자의 사용량을 읽지 않는다 */
    @Bean
    AiTokenUseCase aiTokenUseCase(@Value("${answerfit.ai-token.anthropic-admin-key:}") String anthropicKey,
            @Value("${answerfit.ai-token.openai-admin-key:}") String openAiKey,
            @Value("${answerfit.ai-token.anthropic-url:https://api.anthropic.com}") URI anthropicUrl,
            @Value("${answerfit.ai-token.openai-url:https://api.openai.com}") URI openAiUrl,
            JsonMapper json, ObjectProvider<LlmStatusPort> statuses, BudgetPort budgets, ActiveProviderPort active,
            UsageLedgerPort ledger, RecordAdminAction audit) {
        return new AiTokenService(List.of(new AnthropicAdminUsage(anthropicUrl, anthropicKey, json),
                new OpenAiAdminUsage(openAiUrl, openAiKey, json)), statuses::getIfAvailable, budgets, active, ledger, audit,
                Clock.systemUTC());
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "answerfit.interview.ai.enabled", havingValue = "true")
    static class Alerts {

        @Bean
        LlmStatusPort llmStatusPort(@Value("${answerfit.interview.ai.url}") URI base,
                @Value("${answerfit.interview.ai.token:}") String token, JsonMapper json, ActiveProviderPort active,
                UsageLedgerPort ledger) {
            // 가져온 때의 정시에 더한다. 1분마다 가져오므로 시간 경계에서 많아야 1분 어긋난다.
            return new HttpLlmStatus(base, token, json, active::selection,
                    (source, usage) -> ledger.addSnapshot(source, Instant.now().truncatedTo(ChronoUnit.HOURS), usage));
        }

        @Bean
        AiQuotaAlertService aiQuotaAlertService(LlmStatusPort statuses, AdminRecipientsPort admins,
                PublishNotificationEvent notifications, PlatformTransactionManager transactions) {
            return new AiQuotaAlertService(statuses, admins, notifications, new TransactionTemplate(transactions),
                    Clock.systemUTC());
        }

        @Bean
        @ConditionalOnProperty(name = "answerfit.ai-token.poll-enabled", havingValue = "true", matchIfMissing = true)
        AiQuotaAlertWorker aiQuotaAlertWorker(AiQuotaAlertService alerts,
                @Value("${answerfit.ai-token.alert-enabled:true}") boolean notify) {
            return new AiQuotaAlertWorker(alerts, notify);
        }
    }
}
