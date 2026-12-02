package com.likelion.answerfit.storage.adapter.in.scheduling;
import com.likelion.answerfit.document.application.port.in.DocumentFilesUseCase;
import com.likelion.answerfit.interview.application.port.in.InterviewVideoUseCase;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
@Component
@RequiredArgsConstructor
@Slf4j
public class StorageCleanupWorker {
    private final DocumentFilesUseCase documents;
    private final InterviewVideoUseCase videos;
    @Scheduled(fixedDelayString = "${answerfit.storage.cleanup-delay-ms:60000}")
    public void cleanup() {
        try { documents.cleanupDeleted(); } catch (RuntimeException failure) { log.warn("서류 파일 정리 작업 실패", failure); }
        try { videos.cleanupExpired(); } catch (RuntimeException failure) { log.warn("영상 파일 정리 작업 실패", failure); }
    }
}
