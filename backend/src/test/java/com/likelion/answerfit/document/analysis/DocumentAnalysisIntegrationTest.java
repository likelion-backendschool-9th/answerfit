package com.likelion.answerfit.document.analysis;
import com.likelion.answerfit.document.application.port.in.DocumentFilesUseCase;
import com.likelion.answerfit.document.application.port.out.DocumentAnalyzerPort;
import com.likelion.answerfit.document.application.port.out.DocumentAnalysisPort;
import com.likelion.answerfit.document.application.port.in.DocumentGroupUseCase;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.User;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@SpringBootTest
@AutoConfigureMockMvc
class DocumentAnalysisIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired DocumentFilesUseCase files;
    @Autowired DocumentGroupUseCase groups;
    @Autowired UserPort users;
    @Autowired PlatformTransactionManager manager;
    @MockitoBean DocumentAnalyzerPort analyzer;
    long member() { return new TransactionTemplate(manager).execute(s -> users.save(User.createLocal(java.util.UUID.randomUUID()+"@test.com","hash","분석회원")).getId()); }
    @Test void 권한과_실패상태를_확인하고_재시도하면_실제_저장상태를_갱신한다() throws Exception {
        long owner=member(), other=member();
        long group=files.register(owner,"분석 검증",null,List.of(new DocumentFilesUseCase.Input("JD","JOB_DESCRIPTION","TEXT","Java 개발",null,null)));
        String path="/api/v1/document-groups/"+group+"/analysis";
        when(analyzer.configured()).thenReturn(true);
        when(analyzer.analyze(any())).thenThrow(new IllegalStateException("private document text"))
            .thenReturn(new DocumentAnalysisPort.Result("Java 개발", List.of(new DocumentAnalysisPort.Competency("Java","개발","Java")), List.of()));
        mvc.perform(post(path)).andExpect(status().isUnauthorized());
        mvc.perform(post(path).with(jwt().jwt(t->t.subject(""+other)))).andExpect(status().isForbidden());
        mvc.perform(post(path).with(jwt().jwt(t->t.subject(""+owner)))).andExpect(status().isAccepted());
        for(int n=0;n<100 && groups.list(owner).getFirst().analyzing();n++) Thread.sleep(20);
        var failed=groups.list(owner).getFirst();
        assertThat(failed.analyzing()).isFalse(); assertThat(failed.error()).isNotNull().doesNotContain("private document text");
        mvc.perform(post(path).with(jwt().jwt(t->t.subject(""+owner)))).andExpect(status().isAccepted());
        for(int n=0;n<100 && groups.list(owner).getFirst().analyzing();n++) Thread.sleep(20);
        assertThat(groups.list(owner).getFirst().analyzing()).isFalse(); assertThat(groups.list(owner).getFirst().error()).isNull();
    }
}
