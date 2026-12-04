package com.likelion.answerfit.notification.application.service;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.likelion.answerfit.notification.application.port.in.NotificationEvent;
import com.likelion.answerfit.notification.application.port.in.NotificationInboxUseCase;
import com.likelion.answerfit.notification.application.port.in.RecordNotification;
import com.likelion.answerfit.notification.application.port.in.WatchNotificationInbox;
import com.likelion.answerfit.notification.application.port.out.NotificationInboxStore;
import com.likelion.answerfit.notification.application.port.out.NotificationMemberPort;
import com.likelion.answerfit.notification.application.port.out.VideoReminderGuard;
import com.likelion.answerfit.notification.domain.Notification.Kind;

public final class NotificationService implements NotificationInboxUseCase, RecordNotification, WatchNotificationInbox {
    public static final Duration RETENTION = Duration.ofDays(90);
    private static final DateTimeFormatter EXPIRY_TIME = DateTimeFormatter.ofPattern("M월 d일 HH:mm", Locale.KOREAN)
            .withZone(ZoneId.of("Asia/Seoul"));

    private final NotificationInboxStore store;
    private final NotificationMemberPort members;
    private final VideoReminderGuard videoReminders;
    private final Clock clock;

    public NotificationService(NotificationInboxStore store, NotificationMemberPort members,
            VideoReminderGuard videoReminders, Clock clock) {
        this.store = store;
        this.members = members;
        this.videoReminders = videoReminders;
        this.clock = clock;
    }

    @Override
    public Page list(long memberId, Cursor cursor, int limit) {
        checkMember(memberId);
        if (limit < 1 || limit > 50 || (cursor != null && cursor.id() <= 0)) throw new Rejected(Failure.INVALID_INPUT);
        return store.list(memberId, cursor, limit, clock.instant());
    }

    @Override
    public ReadResult read(long memberId, long notificationId) {
        checkMember(memberId);
        return store.markRead(memberId, notificationId, clock.instant())
                .orElseThrow(() -> new Rejected(Failure.NOT_FOUND));
    }

    @Override
    public void record(NotificationEvent event) {
        var expiresAt = event.occurredAt().plus(RETENTION);
        if (!expiresAt.isAfter(clock.instant())) return;
        String content = switch (event.kind()) {
            case NOTICE_PUBLISHED -> "새 공지사항이 게시됐어요.";
            case QUESTION_APPROVED -> "등록한 질문이 승인됐어요.";
            case QUESTION_REJECTED -> "등록한 질문이 반려됐어요.";
            case REPORT_DISMISSED -> "접수한 신고가 기각됐어요.";
            case REPORT_QUESTION_HIDDEN -> "신고한 질문이 숨김 처리됐어요.";
            case REPORT_QUESTION_DELETED -> "신고한 질문이 삭제됐어요.";
            case VIDEO_EXPIRING -> "면접 영상이 " + EXPIRY_TIME.format(event.videoExpiresAt()) + "에 삭제돼요.";
            case VIDEO_DELETED -> "면접 영상이 삭제됐어요.";
            case ANALYSIS_COMPLETED -> "면접 영상의 AI 분석이 완료됐어요.";
            case AI_QUOTA_EXHAUSTED -> (event.targetId() == 1 ? "Claude" : "GPT")
                    + " 크레딧이나 사용 한도가 소진돼 AI 면접을 진행할 수 없어요.";
            case ERROR_LOGGED -> "새 오류가 생겼어요. 오류 로그를 확인해 주세요.";
            case ADMIN_MESSAGE -> store.adminMessage(event.targetId()).orElse(null);
        };
        if (content == null) return;
        if (event.kind() == Kind.VIDEO_EXPIRING) {
            videoReminders.whenCurrent(event.targetId(), event.recipientId(), event.videoExpiresAt(), () -> {
                // A worker can reach the deadline while waiting for a concurrent session update.
                if (event.videoExpiresAt().isAfter(clock.instant())) store.save(event, content, expiresAt);
            });
            return;
        }
        store.save(event, content, expiresAt);
    }

    @Override
    public Version current(long memberId) {
        checkMember(memberId);
        return store.versions(Set.of(memberId)).get(memberId);
    }

    @Override
    public Map<Long, Version> activeVersions(Set<Long> memberIds) {
        return store.versions(members.activeMembers(memberIds));
    }

    private void checkMember(long memberId) {
        if (!members.activeMembers(Set.of(memberId)).contains(memberId)) throw new Rejected(Failure.FORBIDDEN);
    }
}
