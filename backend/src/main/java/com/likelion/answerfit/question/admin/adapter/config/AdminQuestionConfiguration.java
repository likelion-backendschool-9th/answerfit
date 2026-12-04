package com.likelion.answerfit.question.admin.adapter.config;

import java.net.URI;
import java.time.Clock;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.likelion.answerfit.question.admin.adapter.out.generation.HttpQuestionAnswerGenerator;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionCommands;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionQueries;
import com.likelion.answerfit.question.admin.application.port.in.RunQuestionAnswerJob;
import com.likelion.answerfit.question.admin.application.port.out.AdminAnswerQueue;
import com.likelion.answerfit.question.admin.application.port.out.AdminAuditTrail;
import com.likelion.answerfit.question.admin.application.port.out.AdminGenerationJobs;
import com.likelion.answerfit.question.admin.application.port.out.AdminModerationNotifications;
import com.likelion.answerfit.question.admin.application.port.out.AdminQuestionReadPort;
import com.likelion.answerfit.question.admin.application.port.out.AdminQuestionStore;
import com.likelion.answerfit.question.admin.application.port.out.QuestionAnswerGenerator;
import com.likelion.answerfit.question.admin.application.service.AdminQuestionCommandService;
import com.likelion.answerfit.question.admin.application.service.AdminQuestionQueryService;
import com.likelion.answerfit.question.admin.application.service.QuestionAnswerJobService;

@Configuration(proxyBeanMethods = false)
class AdminQuestionConfiguration {

    @Bean
    @ConditionalOnProperty(name = "answerfit.question.ai.enabled", havingValue = "true")
    QuestionAnswerGenerator questionAnswerGenerator(@Value("${answerfit.question.ai.url}") URI endpoint,
            @Value("${answerfit.question.ai.token:}") String token) {
        return new HttpQuestionAnswerGenerator(endpoint, token);
    }
    @Bean
    RunQuestionAnswerJob runQuestionAnswerJob(AdminGenerationJobs jobs, ObjectProvider<QuestionAnswerGenerator> generators) {
        return new QuestionAnswerJobService(jobs, generators::getIfAvailable, Clock.systemUTC());
    }

    @Bean
    AdminQuestionCommands adminQuestionCommands(AdminQuestionStore store, AdminAnswerQueue queue, AdminModerationNotifications events,
            AdminAuditTrail audit) {
        return new AdminQuestionCommandService(store, queue, events, audit);
    }

    @Bean
    AdminQuestionQueries adminQuestionQueries(AdminQuestionReadPort read) {
        return new AdminQuestionQueryService(read);
    }
}
