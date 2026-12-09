package com.likelion.answerfit.document.adapter.out.ai;

import com.likelion.answerfit.document.application.port.out.DocumentAnalysisPort;
import com.likelion.answerfit.document.application.port.out.DocumentAnalyzerPort;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.storage.application.port.out.BlobStoragePort;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;

@Component
public class HttpDocumentAnalyzer implements DocumentAnalyzerPort {
    private final String url;
    private final String token;
    private final BlobStoragePort files;
    private final JsonMapper json;
    private final HttpClient client =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();

    public HttpDocumentAnalyzer(
            @Value("${answerfit.document.ai-url:}") String url,
            @Value("${answerfit.document.ai-token:}") String token,
            BlobStoragePort files,
            JsonMapper json) {
        this.url = url;
        this.token = token;
        this.files = files;
        this.json = json;
    }

    public boolean configured() {
        return !url.isBlank() && !token.isBlank();
    }

    public record Response(
            String requestId,
            String text,
            List<DocumentAnalysisPort.Competency> competencies,
            List<DocumentAnalysisPort.Competency> coreValues) {}

    private static final int MAX_JOB_SKILLS = 20;
    private static final int MAX_CORE_VALUES = 10;

    public DocumentAnalysisPort.Result analyze(DocumentAnalysisPort.Input input) throws Exception {
        String requestId = UUID.randomUUID().toString();
        Map<String, Object> payload = new HashMap<>();
        payload.put("requestId", requestId);
        payload.put("source", input.source());
        payload.put("docType", input.type());
        if (input.source().equals("FILE")) {
            try (var stream = files.open(input.key())) {
                byte[] bytes = stream.readNBytes(5 * 1024 * 1024 + 1);
                if (bytes.length > 5 * 1024 * 1024)
                    throw new IllegalArgumentException("PDF too large");
                payload.put("pdfBase64", Base64.getEncoder().encodeToString(bytes));
            }
        } else if (input.source().equals("URL")) payload.put("url", input.url());
        else payload.put("text", input.text());
        var request =
                HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofSeconds(100))
                        .header("X-Internal-Token", token)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload)))
                        .build();
        var pending = client.sendAsync(request, info -> new LimitedBody());
        HttpResponse<byte[]> response;
        try {
            response = pending.get(100, TimeUnit.SECONDS);
        } catch (Exception failure) {
            pending.cancel(true);
            throw failure;
        }
        {
            byte[] bytes = response.body();
            if (response.statusCode() != 200) {
                String message = "AI 분석 서버 호출에 실패했어요. 연결 설정을 확인한 뒤 다시 시도해 주세요.";
                if (response.statusCode() == 422)
                    message = "본문을 추출하지 못했어요. 암호·스캔 PDF나 미허용 링크는 텍스트로 붙여 넣어 주세요.";
                throw new CustomException(ErrorCode.INVALID_INPUT, message);
            }
            var result = json.readValue(bytes, Response.class);
            if (!requestId.equals(result.requestId())
                    || result.text() == null
                    || result.text().isBlank()
                    || result.text().length() > 100000
                    || result.competencies() == null)
                throw new IllegalArgumentException("invalid analysis");
            // 핵심가치가 없는 응답(이전 AI 서버)은 빈 목록으로 본다.
            var coreValues = result.coreValues() == null ? List.<DocumentAnalysisPort.Competency>of() : result.coreValues();
            requireValid(result.competencies(), MAX_JOB_SKILLS);
            requireValid(coreValues, MAX_CORE_VALUES);
            if (!input.type().equals("JOB_DESCRIPTION") && !(result.competencies().isEmpty() && coreValues.isEmpty()))
                throw new IllegalArgumentException("unexpected competencies");
            return new DocumentAnalysisPort.Result(result.text(), result.competencies(), coreValues);
        }
    }

    /** 인용이 원문에 있는지는 AI 서버의 공통 추출기가 공백·문장부호를 맞춰 확인한다. 여기서는 저장할 수 있는 값인지만 본다. */
    private static void requireValid(List<DocumentAnalysisPort.Competency> items, int max) {
        if (items.size() > max) throw new IllegalArgumentException("too many competencies");
        Set<String> names = new HashSet<>();
        for (var c : items)
            if (c == null
                    || c.name() == null
                    || c.name().isBlank()
                    || c.name().length() > 100
                    || !names.add(c.name().trim())
                    || c.description() == null
                    || c.description().isBlank()
                    || c.description().length() > 2000
                    || c.evidence() == null
                    || c.evidence().isBlank()
                    || c.evidence().length() > 2000)
                throw new IllegalArgumentException("invalid competency");
    }

    private static final class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private Flow.Subscription subscription;

        public CompletionStage<byte[]> getBody() {
            return result;
        }

        public void onSubscribe(Flow.Subscription subscription) {
            this.subscription = subscription;
            subscription.request(1);
        }

        public void onNext(List<ByteBuffer> buffers) {
            for (var buffer : buffers) {
                if (bytes.size() + buffer.remaining() > 1024 * 1024) {
                    subscription.cancel();
                    result.completeExceptionally(
                            new IllegalArgumentException("analysis response too large"));
                    return;
                }
                byte[] chunk = new byte[buffer.remaining()];
                buffer.get(chunk);
                bytes.writeBytes(chunk);
            }
            subscription.request(1);
        }

        public void onError(Throwable error) {
            result.completeExceptionally(error);
        }

        public void onComplete() {
            result.complete(bytes.toByteArray());
        }
    }
}
