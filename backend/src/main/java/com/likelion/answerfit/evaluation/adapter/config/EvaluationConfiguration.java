package com.likelion.answerfit.evaluation.adapter.config;

import java.net.URI;
import java.time.Clock;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import com.likelion.answerfit.evaluation.application.port.in.AnswerEvaluationUseCase;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationClient;
import com.likelion.answerfit.evaluation.application.port.out.EvaluationJobs;
import com.likelion.answerfit.evaluation.application.service.AnswerEvaluationService;
import com.likelion.answerfit.evaluation.adapter.out.ai.HttpEvaluationClient;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;

import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
class EvaluationConfiguration {

    @Bean
    @ConditionalOnProperty(name = "answerfit.evaluation.ai.enabled", havingValue = "true")
    EvaluationClient evaluationClient(@Value("${answerfit.evaluation.ai.url}") URI base,
            @Value("${answerfit.evaluation.ai.token:}") String token, JsonMapper json) {
        return new HttpEvaluationClient(base, token, json);
    }

    @Bean
    AnswerEvaluationUseCase answerEvaluationUseCase(EvaluationJobs jobs, ObjectProvider<EvaluationClient> clients,
            MemberUseCase members) {
        return new AnswerEvaluationService(jobs, clients::getIfAvailable, members, Clock.systemUTC());
    }

    /** 동시에 판정할 스레드 수. AI 서버의 LLM 동시 호출 상한보다 작게 둔다. */
    @Bean
    @ConditionalOnProperty(name = "answerfit.evaluation.ai.enabled", havingValue = "true")
    ThreadPoolTaskExecutor answerEvaluationExecutor(@Value("${answerfit.evaluation.workers:2}") int workers) {
        var executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(workers);
        executor.setMaxPoolSize(workers);
        executor.setQueueCapacity(0);
        executor.setThreadNamePrefix("answer-evaluation-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        return executor;
    }
}
