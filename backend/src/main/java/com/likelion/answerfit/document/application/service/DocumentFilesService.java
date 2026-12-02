package com.likelion.answerfit.document.application.service;

import com.likelion.answerfit.document.application.port.in.DocumentFilesUseCase;
import com.likelion.answerfit.document.application.port.out.DocumentFilesPort;
import com.likelion.answerfit.document.application.port.out.DocumentFilesPort.Source;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.storage.application.port.out.BlobStoragePort;
import com.likelion.answerfit.storage.application.service.FileTransactions;
import com.likelion.answerfit.storage.domain.Download;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(rollbackFor = IOException.class)
public class DocumentFilesService implements DocumentFilesUseCase {
    public static final long PDF_MAX = 5L * 1024 * 1024;
    public static final int TEXT_MAX = 100_000;
    private final DocumentFilesPort documents;
    private final BlobStoragePort files;
    private final FileTransactions transactions;
    private final MemberUseCase members;

    private void member(long memberId) {
        if (members.getMe(memberId).isSuspended()) throw new CustomException(ErrorCode.SUSPENDED);
    }

    private void invalid(String message) {
        throw new CustomException(ErrorCode.INVALID_INPUT, message);
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public long register(long memberId, String name, LocalDate interviewDate, List<Input> inputs)
            throws IOException {
        member(memberId);
        if (name == null
                || name.isBlank()
                || name.trim().codePointCount(0, name.trim().length()) > 30)
            invalid("그룹 이름은 1~30자로 입력해 주세요.");
        if (inputs == null || inputs.isEmpty() || inputs.size() > 10) invalid("서류는 1~10개 등록해 주세요.");
        var prepared = new ArrayList<Source>();
        var stagedKeys = new ArrayList<String>();
        boolean committed = false;
        try {
            for (Input input : inputs) {
                if (input == null
                        || input.title() == null
                        || input.title().isBlank()
                        || input.title().trim().codePointCount(0, input.title().trim().length())
                                > 200) invalid("서류 제목은 1~200자로 입력해 주세요.");
                if (input.type() == null
                        || !Set.of("COVER_LETTER", "JOB_DESCRIPTION", "PORTFOLIO")
                                .contains(input.type())) invalid("서류 종류를 확인해 주세요.");
                Source source;
                switch (input.source() == null ? "" : input.source()) {
                    case "FILE" -> {
                        if (input.upload() == null) {
                            invalid("PDF 파일을 선택해 주세요.");
                            return 0;
                        }
                        if (input.upload().filename() == null
                                || input.upload().filename().length() > 255)
                            invalid("파일 이름은 255자 이내로 입력해 주세요.");
                        var saved = files.save(input.upload(), PDF_MAX, Set.of("application/pdf"));
                        stagedKeys.add(saved.key());
                        source =
                                new Source(
                                        "FILE",
                                        input.title(),
                                        saved.key(),
                                        input.upload().filename(),
                                        null,
                                        null);
                    }
                    case "TEXT" -> {
                        if (input.text() == null
                                || input.text().isBlank()
                                || input.text().length() > TEXT_MAX)
                            invalid("본문은 1~100000자로 입력해 주세요.");
                        source = new Source("TEXT", input.title(), null, null, input.text(), null);
                    }
                    case "URL" -> {
                        try {
                            var url = URI.create(input.url());
                            if (!Set.of("http", "https").contains(url.getScheme())
                                    || url.getHost() == null
                                    || url.getUserInfo() != null
                                    || input.url().length() > 1000) invalid("HTTP(S) 링크를 입력해 주세요.");
                        } catch (IllegalArgumentException | NullPointerException error) {
                            invalid("HTTP(S) 링크를 입력해 주세요.");
                        }
                        source = new Source("URL", input.title(), null, null, null, input.url());
                    }
                    default -> {
                        invalid("PDF·텍스트·링크 중 하나를 선택해 주세요.");
                        return 0;
                    }
                }
                prepared.add(source);
            }
            long groupId =
                    transactions.write(
                            () -> {
                                member(memberId);
                                long id =
                                        documents.createGroup(memberId, name.trim(), interviewDate);
                                for (int index = 0; index < inputs.size(); index++) {
                                    Input input = inputs.get(index);
                                    documents.add(
                                            memberId,
                                            id,
                                            input.type(),
                                            input.title().trim(),
                                            prepared.get(index));
                                }
                                return id;
                            });
            committed = true;
            return groupId;
        } finally {
            if (!committed) stagedKeys.forEach(transactions::removeUnused);
        }
    }

    @Transactional(readOnly = true)
    public Download download(long memberId, long id) throws IOException {
        member(memberId);
        var source =
                documents
                        .find(memberId, id)
                        .orElseThrow(
                                () ->
                                        new CustomException(
                                                ErrorCode.API_NOT_FOUND, "원본을 찾을 수 없어요."));
        if (source.type().equals("FILE")) {
            var blob =
                    files.find(source.key())
                            .orElseThrow(
                                    () ->
                                            new CustomException(
                                                    ErrorCode.API_NOT_FOUND, "저장된 원본이 없어요."));
            return new Download(
                    source.filename() == null ? source.title() + ".pdf" : source.filename(),
                    blob.mediaType(),
                    blob.size(),
                    () -> files.open(blob.key()));
        }
        byte[] text =
                (source.type().equals("URL") ? source.url() : source.text())
                        .getBytes(StandardCharsets.UTF_8);
        return new Download(
                source.title() + (source.type().equals("URL") ? ".url.txt" : ".txt"),
                "text/plain;charset=UTF-8",
                text.length,
                () -> new ByteArrayInputStream(text));
    }

    public void cleanupDeleted() {
        for (var deleted : documents.deletedFiles()) {
            try {
                files.delete(deleted.key());
                documents.fileDeleted(deleted.id(), deleted.key());
            } catch (IOException | CustomException error) {
                log.warn("삭제된 서류 원본 정리 실패: {}", deleted.id(), error);
            }
        }
    }
}
