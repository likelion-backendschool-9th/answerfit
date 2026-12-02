package com.likelion.answerfit.aitoken.adapter.config;

import java.net.URI;
import java.time.Clock;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.likelion.answerfit.aitoken.adapter.in.scheduling.AiQuotaAlertWorker;
import com.likelion.answerfit.aitoken.adapter.out.ai.HttpLlmStatus;
import com.likelion.answerfit.aitoken.application.port.out.AdminRecipientsPort;
import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort;
import com.likelion.answerfit.aitoken.application.service.AiQuotaAlertService;
import com.likelion.answerfit.notification.application.port.in.PublishNotificationEvent;

import tools.jackson.databind.json.JsonMapper;

/** 면접 진행과 같은 AI 서버 설정(answerfit.interview.ai.*)을 쓴다. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "answerfit.interview.ai.enabled", havingValue = "true")
class AiTokenConfiguration {

    @Bean
    LlmStatusPort llmStatusPort(@Value("${answerfit.interview.ai.url}") URI base,
            @Value("${answerfit.interview.ai.token:}") String token, JsonMapper json) {
        return new HttpLlmStatus(base, token, json);
    }

    @Bean
    AiQuotaAlertService aiQuotaAlertService(LlmStatusPort statuses, AdminRecipientsPort admins,
            PublishNotificationEvent notifications, PlatformTransactionManager transactions) {
        return new AiQuotaAlertService(statuses, admins, notifications, new TransactionTemplate(transactions),
                Clock.systemUTC());
    }

    @Bean
    @ConditionalOnProperty(name = "answerfit.ai-token.alert-enabled", havingValue = "true", matchIfMissing = true)
    AiQuotaAlertWorker aiQuotaAlertWorker(AiQuotaAlertService alerts) {
        return new AiQuotaAlertWorker(alerts);
    }
}
