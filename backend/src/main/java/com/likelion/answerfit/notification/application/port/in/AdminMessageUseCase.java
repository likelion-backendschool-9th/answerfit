package com.likelion.answerfit.notification.application.port.in;

import java.time.Instant;
import java.util.List;

/** 관리자가 알림으로 보내는 한 줄 메시지. docs/backend/notification/admin-message.md */
public interface AdminMessageUseCase {

    int MAX_LENGTH = 200;

    /** 회원 전체에게 보낸다 */
    void sendToMembers(long adminId, String content);

    /** 다른 관리자 한 명에게 보낸다 */
    void sendToAdmin(long adminId, long recipientId, String content);

    /** 회원 전체에게 보낸 메시지, 최신순 */
    List<Sent> recentBroadcasts();

    record Sent(long id, String sender, String content, Instant sentAt) {
    }
}
