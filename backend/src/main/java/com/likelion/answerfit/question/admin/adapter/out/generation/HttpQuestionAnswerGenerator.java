package com.likelion.answerfit.question.admin.adapter.out.generation;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;

import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.likelion.answerfit.question.admin.application.port.out.QuestionAnswerGenerator;

public final class HttpQuestionAnswerGenerator implements QuestionAnswerGenerator {

    private final RestClient client;
    private final URI endpoint;

    public HttpQuestionAnswerGenerator(URI endpoint, String token) {
        String scheme = endpoint.getScheme();
        if (endpoint.getHost() == null || endpoint.getUserInfo() != null || endpoint.getFragment() != null
                || (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme))) {
            throw new IllegalArgumentException("AI 생성 주소는 HTTP(S) URL이어야 합니다.");
        }
        this.endpoint = endpoint;
        var transport = java.net.http.HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .followRedirects(java.net.http.HttpClient.Redirect.NEVER).build();
        var factory = new JdkClientHttpRequestFactory(transport);
        factory.setReadTimeout(Duration.ofSeconds(30));
        this.client = RestClient.builder().requestFactory(factory)
                .defaultHeaders(headers -> { if (!token.isBlank()) headers.set("X-Internal-Token", token); }).build();
    }

    @Override
    public Generated generate(Request request) throws GenerationFailure {
        try {
            return client.post().uri(endpoint).header("Idempotency-Key", request.generationId()).body(request)
                    .retrieve().body(Generated.class);
        } catch (org.springframework.web.client.RestClientResponseException failure) {
            int status = failure.getStatusCode().value();
            throw new GenerationFailure(status == 408 || status == 429 || status >= 500);
        } catch (RestClientException failure) {
            throw new GenerationFailure(failure.contains(IOException.class));
        }
    }
}
