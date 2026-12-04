package com.likelion.answerfit.notification.application.port.out;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.likelion.answerfit.notification.application.port.in.NotificationEvent;
import com.likelion.answerfit.notification.application.port.in.NotificationInboxUseCase.Cursor;
import com.likelion.answerfit.notification.application.port.in.NotificationInboxUseCase.Page;
import com.likelion.answerfit.notification.application.port.in.NotificationInboxUseCase.ReadResult;
import com.likelion.answerfit.notification.application.port.in.WatchNotificationInbox.Version;

public interface NotificationInboxStore {
    Page list(long memberId, Cursor cursor, int limit, Instant now);
    Optional<ReadResult> markRead(long memberId, long notificationId, Instant now);
    void save(NotificationEvent event, String content, Instant expiresAt);
    Map<Long, Version> versions(Set<Long> memberIds);
    /** 관리자가 보낸 메시지를 알림 문장으로. 회원 전체에게 보낸 것은 글만, 관리자에게 보낸 것은 "보낸 관리자: 글"이다 */
    Optional<String> adminMessage(long messageId);
}
