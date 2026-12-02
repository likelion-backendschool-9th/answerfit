package com.likelion.answerfit.storage.application.service;
import java.io.IOException;
import com.likelion.answerfit.storage.application.port.out.BlobStoragePort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
@Component
@RequiredArgsConstructor
@Slf4j
public class FileTransactions {
    private final BlobStoragePort files;
    public void removeOnRollback(String key) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) return;
                try { files.delete(key); } catch (IOException error) { log.error("롤백 파일 정리 실패: {}", key, error); }
            }
        });
    }
}
