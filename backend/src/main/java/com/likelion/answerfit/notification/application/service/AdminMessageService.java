package com.likelion.answerfit.notification.application.service;

import java.time.Clock;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.audit.application.port.in.AdminAction;
import com.likelion.answerfit.audit.application.port.in.RecordAdminAction;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.notification.application.port.in.AdminMessageUseCase;
import com.likelion.answerfit.notification.application.port.in.NotificationEvent;
import com.likelion.answerfit.notification.application.port.in.PublishNotificationEvent;
import com.likelion.answerfit.notification.application.port.out.AdminMessageStore;
import com.likelion.answerfit.notification.domain.Notification.Kind;

/** 메시지를 저장하고 같은 트랜잭션에서 알림 이벤트와 관리자 이력을 남긴다. docs/backend/notification/admin-message.md */
@Service
@Transactional
public class AdminMessageService implements AdminMessageUseCase {

    static final int RECENT = 20;

    private final AdminMessageStore store;
    private final PublishNotificationEvent notifications;
    private final RecordAdminAction audit;
    private final Clock clock;

    @Autowired
    public AdminMessageService(AdminMessageStore store, PublishNotificationEvent notifications, RecordAdminAction audit) {
        this(store, notifications, audit, Clock.systemUTC());
    }

    AdminMessageService(AdminMessageStore store, PublishNotificationEvent notifications, RecordAdminAction audit, Clock clock) {
        this.store = store;
        this.notifications = notifications;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public void sendToMembers(long adminId, String content) {
        String text = validate(content);
        long id = send(adminId, null, text);
        audit.record(new RecordAdminAction.Entry(adminId, AdminAction.MESSAGE_SEND_ALL, Long.toString(id), text, null, null));
    }

    @Override
    public void sendToAdmin(long adminId, long recipientId, String content) {
        String text = validate(content);
        if (recipientId == adminId) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "자기 자신에게는 보낼 수 없어요.");
        }
        String nickname = store.activeAdminNickname(recipientId).orElseThrow(() -> new CustomException(ErrorCode.NOT_ADMIN));
        send(adminId, recipientId, text);
        audit.record(new RecordAdminAction.Entry(adminId, AdminAction.MESSAGE_SEND_ADMIN, Long.toString(recipientId), nickname,
                null, text));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Sent> recentBroadcasts() {
        return store.recentBroadcasts(RECENT);
    }

    private long send(long adminId, Long recipientId, String text) {
        var now = clock.instant();
        long id = store.save(adminId, recipientId, text, now);
        notifications.append(() -> new NotificationEvent("ADMIN_MESSAGE:" + id, Kind.ADMIN_MESSAGE, recipientId, id, now, null));
        return id;
    }

    /** 알림 한 줄에 들어가는 글만 받는다 */
    static String validate(String content) {
        String text = content == null ? "" : content.strip();
        if (text.isEmpty() || text.length() > MAX_LENGTH || text.contains("\n") || text.contains("\r")) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "메시지는 줄바꿈 없이 1~" + MAX_LENGTH + "자로 써 주세요.");
        }
        return text;
    }
}
