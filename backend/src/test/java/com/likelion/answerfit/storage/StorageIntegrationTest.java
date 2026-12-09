package com.likelion.answerfit.storage;

import com.likelion.answerfit.document.application.port.in.DocumentFilesUseCase;
import com.likelion.answerfit.document.application.port.in.DocumentGroupUseCase;
import com.likelion.answerfit.document.entity.Document;
import com.likelion.answerfit.interview.application.port.in.InterviewVideoUseCase;
import com.likelion.answerfit.interview.entity.*;
import com.likelion.answerfit.storage.application.port.out.BlobStoragePort;
import com.likelion.answerfit.storage.domain.Upload;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.User;
import jakarta.persistence.EntityManager;
import java.io.ByteArrayInputStream;
import java.nio.file.*;
import java.time.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.http.HttpMethod;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// 권한·실제 파일·롤백·Range 회귀. 각 트랜잭션을 실제 완료시켜 파일 콜백도 검사한다.
@SpringBootTest
@AutoConfigureMockMvc
@Sql("/sql/answer-evaluation-h2.sql")
class StorageIntegrationTest {
    static final Path directory;
    static { try { directory = Files.createTempDirectory("answerfit-storage-test-"); } catch (Exception e) { throw new ExceptionInInitializerError(e); } }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("answerfit.storage.directory", directory::toString);
        registry.add("answerfit.storage.cleanup-delay-ms", () -> "3600000");
    }
    @Autowired MockMvc mvc;
    @Autowired UserPort users;
    @Autowired EntityManager em;
    @Autowired DocumentFilesUseCase documents;
    @Autowired DocumentGroupUseCase groups;
    @Autowired InterviewVideoUseCase videos;
    @Autowired BlobStoragePort files;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.likelion.answerfit.document.application.port.out.DocumentFilesPort documentStore;
    @Autowired PlatformTransactionManager manager;
    <T> T tx(java.util.function.Supplier<T> body) { return new TransactionTemplate(manager).execute(status -> body.get()); }
    long member() { return tx(() -> users.save(User.createLocal(java.util.UUID.randomUUID()+"@test.com", "hash", "테스트회원")).getId()); }
    final byte[] pdf = "%PDF-1.7\noriginal".getBytes();
    final byte[] webm = {0x1a, 0x45, (byte)0xdf, (byte)0xa3, 1, 2, 3, 4, 5, 6};
    Upload upload(byte[] bytes, String type) { return new Upload("original", type, bytes.length, () -> new ByteArrayInputStream(bytes)); }
    @Test void 등록한_PDF_텍스트_링크를_본인만_내려받고_삭제후_실제파일도_정리한다() throws Exception {
        long owner = member(), other = member();
        String request = """
            {"name":"지원서","interviewDate":"2027-01-01","documents":[
            {"title":"PDF","type":"COVER_LETTER","source":"FILE","filePart":"pdf"},
            {"title":"본문","type":"PORTFOLIO","source":"TEXT","text":"줄1\\n줄2"},
            {"title":"링크","type":"JOB_DESCRIPTION","source":"URL","url":"https://example.com/job"}]}
            """;
        mvc.perform(multipart("/api/v1/document-groups")
            .file(new MockMultipartFile("request", "request.json", "application/json", request.getBytes(java.nio.charset.StandardCharsets.UTF_8)))
            .file(new MockMultipartFile("pdf", "original.pdf", "application/pdf", pdf)).with(jwt().jwt(t -> t.subject(""+owner))))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.data.id").isString());
        var docs = tx(() -> em.createQuery("select d from Document d where d.userId = :owner order by d.id", Document.class).setParameter("owner", owner).getResultList());
        long group = docs.getFirst().getDocumentGroup().getId();
        mvc.perform(get("/api/v1/documents/{id}/download", docs.getFirst().getId()).with(jwt().jwt(t -> t.subject(""+owner))))
            .andExpect(status().isOk()).andExpect(content().bytes(pdf)).andExpect(header().string("Cache-Control", "private, no-store"));
        mvc.perform(get("/api/v1/documents/{id}/download", docs.getFirst().getId()).with(jwt().jwt(t -> t.subject(""+other)))).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/documents/{id}/download", docs.getFirst().getId())).andExpect(status().isUnauthorized());
        assertThat(documents.download(owner, docs.get(1).getId()).content().open().readAllBytes()).isEqualTo("줄1\n줄2".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(documents.download(owner, docs.get(2).getId()).content().open().readAllBytes()).isEqualTo("https://example.com/job".getBytes());
        String key = docs.getFirst().getFileKey();
        groups.delete(owner, group); documents.cleanupDeleted();
        assertThat(files.find(key)).isEmpty();
        assertThatThrownBy(() -> documents.download(owner, docs.getFirst().getId())).isInstanceOf(com.likelion.answerfit.global.exception.CustomException.class);
    }
    @Test void 후속서류_검증실패면_DB와_먼저쓴파일_모두_롤백한다() throws Exception {
        long owner = member(); long before;
        try (var entries = Files.list(directory)) { before = entries.count(); }
        var good = new DocumentFilesUseCase.Input("PDF", "COVER_LETTER", "FILE", null, null, upload(pdf, "application/pdf"));
        var bad = new DocumentFilesUseCase.Input("링크", "JOB_DESCRIPTION", "URL", null, "file:///etc/passwd", null);
        assertThatThrownBy(() -> documents.register(owner, "롤백", null, List.of(good, bad))).isInstanceOf(com.likelion.answerfit.global.exception.CustomException.class);
        assertThat(tx(() -> em.createQuery("select count(g) from DocumentGroup g where g.userId=:id", Long.class).setParameter("id", owner).getSingleResult())).isZero();
        try (var entries = Files.list(directory)) { assertThat(entries.count()).isEqualTo(before); }
    }
    record Seed(long session, long question) {}
    Seed seed(long owner, LocalDate date) { return seed(owner, date, true); }
    Seed seed(long owner, LocalDate date, boolean answered) { return tx(() -> {
        var session = InterviewSession.builder().runMode(RunMode.REAL).companyType(CompanyType.PRIVATE).interviewDate(date).build(); em.persist(session);
        em.persist(Interview.builder().session(session).usersId(owner).sectionOrder((short)1).interviewType(InterviewType.CS).questionCount((short)3).build());
        var q = InterviewQuestion.createGenerated(session, InterviewType.CS, (short)1, "질문", "의도", "힌트", null); em.persist(q);
        if (answered) q.recordAnswer("보존할 답변", null, null, (short)30, null);
        return new Seed(session.getId(), q.getId());
    }); }
    @Test void 영상은_본인만_저장재생하며_Range와_재시도를_지원하고_나가면_원본만_지운다() throws Exception {
        long owner = member(), other = member(); Seed seed = seed(owner, null);
        String path = "/api/v1/interviews/"+seed.session+"/questions/"+seed.question+"/video";
        mvc.perform(multipart(HttpMethod.PUT, path).file(new MockMultipartFile("video", "answer.webm", "video/webm", webm)).with(jwt().jwt(t -> t.subject(""+owner)))).andExpect(status().isOk());
        String key = tx(() -> em.find(InterviewQuestion.class, seed.question).getVideoKey());
        videos.upload(owner, seed.session, seed.question, upload(webm, "video/webm"), null);
        assertThat(tx(() -> em.find(InterviewQuestion.class, seed.question).getVideoKey())).isEqualTo(key);
        assertThat(tx(() -> em.find(InterviewSession.class, seed.session).getVideoExpiresAt())).isBetween(Instant.now().plusSeconds(29*86400), Instant.now().plusSeconds(31*86400));
        mvc.perform(get(path).header("Range", "bytes=2-5").with(jwt().jwt(t -> t.subject(""+owner))))
            .andExpect(status().isPartialContent()).andExpect(header().string("Content-Range", "bytes 2-5/10")).andExpect(content().bytes(java.util.Arrays.copyOfRange(webm, 2, 6)));
        mvc.perform(get(path).with(jwt().jwt(t -> t.subject(""+other)))).andExpect(status().isForbidden());
        mvc.perform(multipart(HttpMethod.PUT, path).file(new MockMultipartFile("video", "answer.webm", "video/webm", webm)).with(jwt().jwt(t -> t.subject(""+other)))).andExpect(status().isForbidden());
        videos.discard(owner, seed.session);
        assertThat(files.find(key)).isEmpty();
        assertThat(tx(() -> em.find(InterviewQuestion.class, seed.question).getAnswerText())).isEqualTo("보존할 답변");
        assertThat(tx(() -> em.find(InterviewQuestion.class, seed.question).getVideoKey())).isNull();
        assertThat(tx(() -> em.find(InterviewSession.class, seed.session).getStatus())).isEqualTo(SessionStatus.CANCELLED);
        mvc.perform(get(path).with(jwt().jwt(t -> t.subject(""+owner)))).andExpect(status().isForbidden());
    }
    @Test void 만료즉시_접근을_막고_배치는_답변을_보존하며_파일을_지운다() throws Exception {
        long owner = member(); Seed seed = seed(owner, LocalDate.now().plusDays(1));
        videos.upload(owner, seed.session, seed.question, upload(webm, "video/webm"), null);
        String key = tx(() -> em.find(InterviewQuestion.class, seed.question).getVideoKey());
        tx(() -> { em.find(InterviewSession.class, seed.session).changeInterviewDate(LocalDate.now().minusDays(2)); return null; });
        assertThatThrownBy(() -> videos.download(owner, seed.session, seed.question)).isInstanceOf(com.likelion.answerfit.global.exception.CustomException.class);
        assertThatThrownBy(() -> videos.upload(owner, seed.session, seed.question, upload(webm, "video/webm"), null)).isInstanceOf(com.likelion.answerfit.global.exception.CustomException.class);
        videos.cleanupExpired(); videos.cleanupExpired();
        assertThat(files.find(key)).isEmpty();
        assertThat(tx(() -> em.find(InterviewQuestion.class, seed.question).getAnswerText())).isEqualTo("보존할 답변");
        assertThat(tx(() -> em.find(InterviewSession.class, seed.session).getVideosDeletedAt())).isNotNull();
    }
    @Test void 먼저읽은_답변을_나중에_저장해도_동시에_올린_영상키를_덮지_않는다() throws Exception {
        long owner = member(); Seed seed = seed(owner, null, false);
        try (var stale = em.getEntityManagerFactory().createEntityManager()) {
            stale.getTransaction().begin();
            var question = stale.find(InterviewQuestion.class, seed.question);
            assertThat(question.getVideoKey()).isNull();
            videos.upload(owner, seed.session, seed.question, upload(webm, "video/webm"), null);
            question.recordAnswer("동시에 저장한 답변", null, null, (short)45, null);
            stale.getTransaction().commit();
        }
        String key = tx(() -> em.find(InterviewQuestion.class, seed.question).getVideoKey());
        assertThat(key).isNotNull(); assertThat(files.find(key)).isPresent();
        assertThat(tx(() -> em.find(InterviewQuestion.class, seed.question).getAnswerText())).isEqualTo("동시에 저장한 답변");
    }

    @Test void 파일복사는_DB트랜잭션_밖에서_수행한다() throws Exception {
        long owner = member();
        Upload pdfInput = new Upload("original.pdf", "application/pdf", pdf.length, () -> {
            assertThat(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return new ByteArrayInputStream(pdf);
        });
        documents.register(owner, "복사 경계", null, List.of(new DocumentFilesUseCase.Input("PDF", "COVER_LETTER", "FILE", null, null, pdfInput)));
        Seed seed = seed(owner, null);
        Upload videoInput = new Upload("original.webm", "video/webm", webm.length, () -> {
            assertThat(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return new ByteArrayInputStream(webm);
        });
        videos.upload(owner, seed.session, seed.question, videoInput, null);
    }
    @Test void 서류제목은_trim후_코드포인트_200자까지_저장한다() throws Exception {
        long owner = member();
        String title = "가".repeat(200);
        long group = documents.register(owner, "제목 경계", null, List.of(new DocumentFilesUseCase.Input("  " + title + "  ", "COVER_LETTER", "TEXT", "본문", null, null)));
        assertThat(tx(() -> em.createQuery("select d.title from Document d where d.documentGroup.id = :id", String.class).setParameter("id", group).getSingleResult())).isEqualTo(title);
        assertThatThrownBy(() -> documents.register(owner, "제목 초과", null, List.of(new DocumentFilesUseCase.Input(title + "가", "COVER_LETTER", "TEXT", "본문", null, null))))
            .isInstanceOf(com.likelion.answerfit.global.exception.CustomException.class);
    }
    @Test void 같은문항의_느린복사중에도_다른업로드가_완료되고_첫연결만_유지한다() throws Exception {
        long owner = member();
        Seed seed = seed(owner, null);
        long before;
        try (var entries = Files.list(directory)) { before = entries.count(); }
        var entered = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        Upload slow = new Upload("slow.webm", "video/webm", webm.length, () -> {
            entered.countDown();
            try {
                if (!release.await(30, java.util.concurrent.TimeUnit.SECONDS)) throw new java.io.IOException("복사 대기 시간 초과");
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new java.io.IOException(error);
            }
            return new ByteArrayInputStream(webm);
        });
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var first = pool.submit(() -> { videos.upload(owner, seed.session, seed.question, slow, null); return null; });
            try {
                assertThat(entered.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
                var second = pool.submit(() -> { videos.upload(owner, seed.session, seed.question, upload(webm, "video/webm"), null); return null; });
                second.get(5, java.util.concurrent.TimeUnit.SECONDS);
                String winner = tx(() -> em.find(InterviewQuestion.class, seed.question).getVideoKey());
                assertThat(winner).isNotNull();
                release.countDown();
                first.get(5, java.util.concurrent.TimeUnit.SECONDS);
                assertThat(tx(() -> em.find(InterviewQuestion.class, seed.question).getVideoKey())).isEqualTo(winner);
                try (var entries = Files.list(directory)) { assertThat(entries.count()).isEqualTo(before + 1); }
            } finally {
                release.countDown();
            }
        }
    }
    @Test void 영상복사중_회차가_취소되면_연결하지않고_새파일을_지운다() throws Exception {
        long owner = member();
        Seed seed = seed(owner, null);
        long before;
        try (var entries = Files.list(directory)) { before = entries.count(); }
        Upload cancelling = new Upload("cancel.webm", "video/webm", webm.length, () -> {
            videos.discard(owner, seed.session);
            return new ByteArrayInputStream(webm);
        });
        assertThatThrownBy(() -> videos.upload(owner, seed.session, seed.question, cancelling, null)).isInstanceOf(com.likelion.answerfit.global.exception.CustomException.class);
        assertThat(tx(() -> em.find(InterviewQuestion.class, seed.question).getVideoKey())).isNull();
        try (var entries = Files.list(directory)) { assertThat(entries.count()).isEqualTo(before); }
    }
    @Test void 두번째_PDF복사실패면_먼저쓴파일과_DB등록을_남기지않는다() throws Exception {
        long owner = member();
        long before;
        try (var entries = Files.list(directory)) { before = entries.count(); }
        var good = new DocumentFilesUseCase.Input("정상", "COVER_LETTER", "FILE", null, null, upload(pdf, "application/pdf"));
        Upload broken = new Upload("broken.pdf", "application/pdf", pdf.length, () -> { throw new java.io.IOException("복사 실패"); });
        var bad = new DocumentFilesUseCase.Input("실패", "PORTFOLIO", "FILE", null, null, broken);
        assertThatThrownBy(() -> documents.register(owner, "복사실패", null, List.of(good, bad))).isInstanceOf(java.io.IOException.class);
        assertThat(tx(() -> em.createQuery("select count(g) from DocumentGroup g where g.userId=:id", Long.class).setParameter("id", owner).getSingleResult())).isZero();
        try (var entries = Files.list(directory)) { assertThat(entries.count()).isEqualTo(before); }
    }
    @Test void DB연결실패면_그룹트랜잭션을_롤백하고_미연결파일도_지운다() throws Exception {
        long owner = member();
        long before;
        try (var entries = Files.list(directory)) { before = entries.count(); }
        org.mockito.Mockito.doThrow(new IllegalStateException("DB 연결 실패"))
            .when(documentStore).add(org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any());
        var input = new DocumentFilesUseCase.Input("원본", "COVER_LETTER", "FILE", null, null, upload(pdf, "application/pdf"));
        assertThatThrownBy(() -> documents.register(owner, "DB롤백", null, List.of(input))).isInstanceOf(org.springframework.dao.InvalidDataAccessApiUsageException.class);
        assertThat(tx(() -> em.createQuery("select count(g) from DocumentGroup g where g.userId=:id", Long.class).setParameter("id", owner).getSingleResult())).isZero();
        try (var entries = Files.list(directory)) { assertThat(entries.count()).isEqualTo(before); }
    }
}
