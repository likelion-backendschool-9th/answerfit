package com.likelion.answerfit.interview.application.service;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.interview.application.port.in.InterviewVideoUseCase;
import com.likelion.answerfit.interview.application.port.out.InterviewVideoPort;
import com.likelion.answerfit.storage.application.port.out.BlobStoragePort;
import com.likelion.answerfit.storage.application.service.FileTransactions;
import com.likelion.answerfit.storage.domain.Download;
import com.likelion.answerfit.storage.domain.Upload;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;

import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Set;

@Service
@Slf4j
@Transactional(rollbackFor = IOException.class)
public class InterviewVideoService implements InterviewVideoUseCase {
    public static final long VIDEO_MAX = 100L * 1024 * 1024;
    // AI 서버 STT가 받는 녹음 크기(AUDIO_MAX_BYTES 기본값)와 같다. 16kHz WAV로 13분쯤이다.
    public static final long AUDIO_MAX = 25L * 1024 * 1024;
    private final InterviewVideoPort videos;
    private final BlobStoragePort files;
    private final FileTransactions transactions;
    private final MemberUseCase members;
    private final Clock clock;

    @Autowired
    public InterviewVideoService(
            InterviewVideoPort videos,
            BlobStoragePort files,
            FileTransactions transactions,
            MemberUseCase members) {
        this(videos, files, transactions, members, Clock.systemUTC());
    }

    public InterviewVideoService(
            InterviewVideoPort videos,
            BlobStoragePort files,
            FileTransactions transactions,
            MemberUseCase members,
            Clock clock) {
        this.videos = videos;
        this.files = files;
        this.transactions = transactions;
        this.members = members;
        this.clock = clock;
    }

    private void member(long id) {
        if (members.getMe(id).isSuspended()) throw new CustomException(ErrorCode.SUSPENDED);
    }

    private void available(InterviewVideoPort.Session session) {
        if (session.deleted()
                || session.cancelled()
                || (session.expiresAt() != null && !session.expiresAt().isAfter(clock.instant())))
            throw new CustomException(ErrorCode.FORBIDDEN, "보관이 끝났거나 종료한 면접의 영상이에요.");
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void upload(long memberId, long sessionId, long questionId, Upload upload)
            throws IOException {
        member(memberId);
        var session =
                videos.owned(memberId, sessionId)
                        .orElseThrow(() -> new CustomException(ErrorCode.FORBIDDEN));
        available(session);
        if (!videos.hasQuestion(sessionId, questionId))
            throw new CustomException(ErrorCode.FORBIDDEN);
        var existing = videos.questionKey(sessionId, questionId);
        if (existing.isPresent() && files.find(existing.get()).isPresent()) return;
        var saved = files.save(upload, VIDEO_MAX, Set.of("video/webm", "video/mp4"));
        boolean attached = false;
        try {
            attached =
                    transactions.write(
                            () -> {
                                // 복사 중 탈퇴·취소·만료되거나 다른 업로드가 먼저 끝났을 수 있다.
                                member(memberId);
                                var current =
                                        videos.lockOwned(memberId, sessionId)
                                                .orElseThrow(
                                                        () ->
                                                                new CustomException(
                                                                        ErrorCode.FORBIDDEN));
                                available(current);
                                if (!videos.hasQuestion(sessionId, questionId))
                                    throw new CustomException(ErrorCode.FORBIDDEN);
                                var key = videos.questionKey(sessionId, questionId);
                                try {
                                    if (key.isPresent() && files.find(key.get()).isPresent())
                                        return false;
                                } catch (IOException error) {
                                    throw new UncheckedIOException(error);
                                }
                                videos.attach(
                                        sessionId,
                                        questionId,
                                        saved.key(),
                                        clock.instant().plus(30, ChronoUnit.DAYS));
                                return true;
                            });
        } catch (UncheckedIOException error) {
            throw error.getCause();
        } finally {
            if (!attached) transactions.removeUnused(saved.key());
        }
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void uploadAudio(long memberId, long sessionId, long questionId, Upload upload) throws IOException {
        member(memberId);
        var session = videos.owned(memberId, sessionId).orElseThrow(() -> new CustomException(ErrorCode.FORBIDDEN));
        available(session);
        if (!videos.hasQuestion(sessionId, questionId)) throw new CustomException(ErrorCode.FORBIDDEN);
        var saved = files.save(upload, AUDIO_MAX, Set.of("audio/wav"));
        String replaced = null;
        boolean attached = false;
        try {
            replaced = transactions.write(() -> {
                member(memberId);
                var current = videos.lockOwned(memberId, sessionId).orElseThrow(() -> new CustomException(ErrorCode.FORBIDDEN));
                available(current);
                // 답을 기록한 뒤에는 글자로 바꾸지 않으므로 받지 않는다.
                if (!videos.unanswered(sessionId, questionId)) throw new CustomException(ErrorCode.INTERVIEW_STATE_CONFLICT, "이미 답한 질문이에요.");
                var previous = videos.audioKey(sessionId, questionId).orElse(null);
                videos.attachAudio(sessionId, questionId, saved.key());
                return previous;
            });
            attached = true;
        } finally {
            if (!attached) transactions.removeUnused(saved.key());
        }
        if (replaced != null) transactions.removeUnused(replaced);
    }

    @Transactional(readOnly = true)
    public Download download(long memberId, long sessionId, long questionId) throws IOException {
        member(memberId);
        var session =
                videos.owned(memberId, sessionId)
                        .orElseThrow(() -> new CustomException(ErrorCode.FORBIDDEN));
        available(session);
        String key =
                videos.questionKey(sessionId, questionId)
                        .orElseThrow(
                                () -> new CustomException(ErrorCode.API_NOT_FOUND, "저장된 영상이 없어요."));
        var blob =
                files.find(key)
                        .orElseThrow(
                                () -> new CustomException(ErrorCode.API_NOT_FOUND, "저장된 영상이 없어요."));
        String extension = blob.mediaType().equals("video/mp4") ? ".mp4" : ".webm";
        return new Download(
                "면접-" + sessionId + "-문항-" + questionId + extension,
                blob.mediaType(),
                blob.size(),
                () -> files.open(key));
    }

    public void discard(long memberId, long sessionId) throws IOException {
        member(memberId);
        var session =
                videos.lockOwned(memberId, sessionId)
                        .orElseThrow(() -> new CustomException(ErrorCode.FORBIDDEN));
        for (String key : session.keys()) files.delete(key);
        videos.clear(sessionId, true);
    }

    public void cleanupExpired() {
        for (long id : videos.expired(clock.instant())) {
            var session = videos.lockExpired(id, clock.instant());
            if (session.isEmpty()) continue;
            try {
                for (String key : session.get().keys()) files.delete(key);
                videos.clear(id, false);
            } catch (IOException error) {
                log.warn("만료 영상 삭제 실패: {}", id, error);
            }
        }
    }
}
