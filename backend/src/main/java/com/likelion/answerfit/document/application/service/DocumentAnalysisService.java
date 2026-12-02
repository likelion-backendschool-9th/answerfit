package com.likelion.answerfit.document.application.service;

import com.likelion.answerfit.document.application.port.in.DocumentAnalysisUseCase;
import com.likelion.answerfit.document.application.port.out.DocumentAnalysisPort;
import com.likelion.answerfit.document.application.port.out.DocumentAnalyzerPort;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

@Service
public class DocumentAnalysisService implements DocumentAnalysisUseCase {
    private final DocumentAnalysisPort data;
    private final DocumentAnalyzerPort analyzer;
    private final MemberUseCase members;
    private final Executor worker;

    public DocumentAnalysisService(
            DocumentAnalysisPort data,
            DocumentAnalyzerPort analyzer,
            MemberUseCase members,
            @Qualifier("documentAnalysisExecutor") Executor worker) {
        this.data = data;
        this.analyzer = analyzer;
        this.members = members;
        this.worker = worker;
    }

    public void analyze(long memberId, long groupId) {
        if (members.getMe(memberId).isSuspended()) throw new CustomException(ErrorCode.SUSPENDED);
        if (!analyzer.configured())
            throw new CustomException(ErrorCode.INVALID_INPUT, "문서 분석 서버 연결 설정이 필요해요.");
        for (var input : data.claim(memberId, groupId, Instant.now())) {
            try {
                worker.execute(() -> run(input));
            } catch (RejectedExecutionException busy) {
                data.fail(input, "분석 요청이 많아요. 잠시 후 다시 시도해 주세요.");
            }
        }
    }

    private void run(DocumentAnalysisPort.Input input) {
        if (!data.start(input, Instant.now())) return;
        try {
            data.complete(input, analyzer.analyze(input));
        } catch (Exception failure) {
            // 제공자의 오류에 원문이 포함될 수 있어 예외/본문을 로그·응답에 담지 않는다.
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            data.fail(
                    input,
                    failure instanceof CustomException known
                            ? known.getMessage()
                            : "본문이나 역량을 분석하지 못했어요. 연결 상태와 원본을 확인한 뒤 다시 시도해 주세요.");
        }
    }
}
