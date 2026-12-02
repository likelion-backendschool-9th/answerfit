package com.likelion.answerfit.storage.application.service;

import com.likelion.answerfit.storage.application.port.out.BlobStoragePort;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.util.function.Supplier;

@Component
@RequiredArgsConstructor
@Slf4j
public class FileTransactions {
    private final BlobStoragePort files;
    private final PlatformTransactionManager manager;

    /** 원본 복사를 마친 뒤 DB 연결만 짧은 트랜잭션에서 완료한다. */
    public <T> T write(Supplier<T> operation) {
        return new TransactionTemplate(manager).execute(status -> operation.get());
    }

    public void removeUnused(String key) {
        try {
            files.delete(key);
        } catch (IOException error) {
            log.error("미연결 파일 정리 실패: {}", key, error);
        }
    }
}
