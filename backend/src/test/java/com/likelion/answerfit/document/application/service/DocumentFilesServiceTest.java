package com.likelion.answerfit.document.application.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.likelion.answerfit.document.application.port.in.DocumentFilesUseCase.Input;
import com.likelion.answerfit.document.application.port.out.DocumentFilesPort;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.storage.application.port.out.BlobStoragePort;
import com.likelion.answerfit.storage.application.service.FileTransactions;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;
import com.likelion.answerfit.user.application.port.in.MemberView;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.List;

class DocumentFilesServiceTest {
    @Test
    void 제목은_trim후_이모지_200코드포인트를_허용하고_201자는_거절한다() throws Exception {
        var documents = mock(DocumentFilesPort.class);
        var files = mock(BlobStoragePort.class);
        var members = mock(MemberUseCase.class);
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(members.getMe(1L)).thenReturn(mock(MemberView.class));
        when(documents.createGroup(1L, "그룹", null)).thenReturn(7L);
        var service =
                new DocumentFilesService(
                        documents, files, new FileTransactions(files, manager), members);
        String title = "😀".repeat(200);
        service.register(
                1L,
                "그룹",
                null,
                List.of(new Input("  " + title + "  ", "COVER_LETTER", "TEXT", "본문", null, null)));
        verify(documents).add(eq(1L), eq(7L), eq("COVER_LETTER"), eq(title), any());
        clearInvocations(documents);
        assertThatThrownBy(
                        () ->
                                service.register(
                                        1L,
                                        "그룹",
                                        null,
                                        List.of(
                                                new Input(
                                                        title + "😀",
                                                        "COVER_LETTER",
                                                        "TEXT",
                                                        "본문",
                                                        null,
                                                        null))))
                .isInstanceOf(CustomException.class);
        verifyNoInteractions(documents, files);
    }
}
