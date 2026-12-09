package com.likelion.answerfit.errorlog.adapter.config;

import java.net.URI;
import java.time.Clock;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.likelion.answerfit.errorlog.adapter.in.logging.ErrorLogAppender;
import com.likelion.answerfit.errorlog.adapter.in.scheduling.ErrorLogWorker;
import com.likelion.answerfit.errorlog.adapter.out.ai.HttpAiErrorLogs;
import com.likelion.answerfit.errorlog.adapter.out.notification.NotificationErrorAlert;
import com.likelion.answerfit.errorlog.application.port.out.AiErrorLogPort;
import com.likelion.answerfit.errorlog.application.port.out.ErrorLogStore;
import com.likelion.answerfit.errorlog.application.service.ErrorLogService;
import com.likelion.answerfit.notification.application.port.in.PublishNotificationEvent;

import tools.jackson.databind.json.JsonMapper;

/** AI 서버 로그는 면접 진행과 같은 AI 서버 설정(answerfit.interview.ai.*)을 쓴다. 꺼져 있으면 Spring 로그만 모은다 */
@Configuration(proxyBeanMethods = false)
class ErrorLogConfiguration {

    @Bean(destroyMethod = "detach")
    ErrorLogAppender errorLogAppender() {
        return ErrorLogAppender.attach();
    }

    @Bean
    ErrorLogService errorLogService(ErrorLogStore store, ObjectProvider<AiErrorLogPort> ai, JdbcTemplate jdbc,
            PublishNotificationEvent notifications, PlatformTransactionManager transactions) {
        return new ErrorLogService(store, ai.getIfAvailable(),
                new NotificationErrorAlert(jdbc, notifications, new TransactionTemplate(transactions)), Clock.systemUTC());
    }

    @Bean
    @ConditionalOnProperty(name = "answerfit.error-log.worker-enabled", havingValue = "true", matchIfMissing = true)
    ErrorLogWorker errorLogWorker(ErrorLogAppender appender, ErrorLogService logs) {
        return new ErrorLogWorker(appender, logs);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "answerfit.interview.ai.enabled", havingValue = "true")
    static class Ai {

        @Bean
        AiErrorLogPort aiErrorLogPort(@Value("${answerfit.interview.ai.url}") URI base,
                @Value("${answerfit.interview.ai.token:}") String token, JsonMapper json) {
            return new HttpAiErrorLogs(base, token, json);
        }
    }
}
