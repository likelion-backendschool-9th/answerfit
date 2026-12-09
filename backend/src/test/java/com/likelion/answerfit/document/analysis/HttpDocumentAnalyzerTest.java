package com.likelion.answerfit.document.analysis;
import com.likelion.answerfit.document.adapter.out.ai.HttpDocumentAnalyzer;
import com.likelion.answerfit.document.application.port.out.DocumentAnalysisPort;
import com.likelion.answerfit.storage.application.port.out.BlobStoragePort;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.mockito.Mockito.mock;
import static org.assertj.core.api.Assertions.*;
class HttpDocumentAnalyzerTest {
    final JsonMapper json=JsonMapper.builder().build();
    private DocumentAnalysisPort.Input input() { return new DocumentAnalysisPort.Input(1,1,1,"claim","JOB_DESCRIPTION","TEXT",null,"Java 개발",null); }
    @Test void 내부토큰과_원문을_보내고_일치한_요청의_근거를_검증한다() throws Exception {
        var headers=new AtomicReference<String>();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/analysis",exchange -> {
            headers.set(exchange.getRequestHeaders().getFirst("X-Internal-Token"));
            var body=json.readTree(exchange.getRequestBody());
            // 인용은 AI 서버가 공백을 맞춰 확인하므로 본문과 글자 그대로 같지 않아도 받는다.
            var response=json.writeValueAsBytes(Map.of("requestId",body.get("requestId").asText(),"text",body.get("text").asText(),
                "competencies",java.util.List.of(Map.of("name","Java","description","개발","evidence","Java  개발")),
                "coreValues",java.util.List.of(Map.of("name","고객 중심","description","고객 가치","evidence","고객"))));
            exchange.sendResponseHeaders(200,response.length);exchange.getResponseBody().write(response);exchange.close();
        }); server.start();
        try {
            var analyzer=new HttpDocumentAnalyzer("http://127.0.0.1:"+server.getAddress().getPort()+"/analysis","secret",mock(BlobStoragePort.class),json);
            var result=analyzer.analyze(input());
            assertThat(result.competencies()).hasSize(1); assertThat(headers.get()).isEqualTo("secret");
            assertThat(result.coreValues()).extracting(DocumentAnalysisPort.Competency::name).containsExactly("고객 중심");
        } finally { server.stop(0); }
    }
    @Test void 다른요청의_응답과_과대응답은_거절한다() throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var bytes=new AtomicReference<byte[]>("{\"requestId\":\"other\",\"text\":\"Java\",\"competencies\":[]}".getBytes(StandardCharsets.UTF_8));
        server.createContext("/analysis",exchange -> {
            exchange.getRequestBody().readAllBytes(); byte[] response=bytes.get();
            exchange.sendResponseHeaders(200,response.length);
            try { exchange.getResponseBody().write(response); } catch(java.io.IOException ignored) {} finally { exchange.close(); }
        });server.start();
        try {
            var analyzer=new HttpDocumentAnalyzer("http://127.0.0.1:"+server.getAddress().getPort()+"/analysis","secret",mock(BlobStoragePort.class),json);
            assertThatThrownBy(() -> analyzer.analyze(input())).isInstanceOf(IllegalArgumentException.class);
            bytes.set(new byte[1024*1024+1]); assertThatThrownBy(() -> analyzer.analyze(input())).isInstanceOf(Exception.class);
        } finally {server.stop(0);}
    }
}
