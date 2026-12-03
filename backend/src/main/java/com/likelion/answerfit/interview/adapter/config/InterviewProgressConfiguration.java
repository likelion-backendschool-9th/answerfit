package com.likelion.answerfit.interview.adapter.config;

import java.net.URI;
import java.time.Clock;

import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.likelion.answerfit.interview.entity.SpeechVoice;
import com.likelion.answerfit.interview.adapter.out.ai.HttpInterviewAi;
import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase;
import com.likelion.answerfit.interview.application.port.out.InterviewAi;
import com.likelion.answerfit.interview.application.port.out.InterviewStore;
import com.likelion.answerfit.interview.application.service.InterviewProgressService;
import com.likelion.answerfit.storage.application.port.out.BlobStoragePort;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;
import com.likelion.answerfit.user.application.port.in.UsageUseCase;

import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
class InterviewProgressConfiguration {

    @Bean
    @ConditionalOnProperty(name = "answerfit.interview.ai.enabled", havingValue = "true")
    InterviewAi interviewAi(@Value("${answerfit.interview.ai.url}") URI base,
            @Value("${answerfit.interview.ai.token:}") String token, JsonMapper json) {
        return new HttpInterviewAi(base, token, json);
    }

    @Bean
    InterviewProgressUseCase interviewProgressUseCase(InterviewStore store, ObjectProvider<InterviewAi> ai,
            MemberUseCase members, UsageUseCase usages, BlobStoragePort files,
            @Value("${answerfit.interview.tts-voice:ko-KR-InJoonNeural}") String male,
            @Value("${answerfit.interview.tts-voice-female:ko-KR-SunHiNeural}") String female) {
        return new InterviewProgressService(store, ai::getIfAvailable, members, usages, files,
                Map.of(SpeechVoice.MALE, male, SpeechVoice.FEMALE, female), Clock.systemUTC());
    }
}
