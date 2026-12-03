package com.likelion.answerfit.aitoken.application.service;

import java.time.Clock;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.transaction.support.TransactionTemplate;

import com.likelion.answerfit.aitoken.application.port.out.AdminRecipientsPort;
import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort;
import com.likelion.answerfit.notification.application.port.in.NotificationEvent;
import com.likelion.answerfit.notification.application.port.in.PublishNotificationEvent;
import com.likelion.answerfit.notification.domain.Notification.Kind;

/**
 * 제공자 크레딧·한도가 소진되면 관리자 전원에게 장애마다 한 번 알린다(#125). docs/backend/aitoken/quota-alert.md
 * 같은 장애인지는 AI 서버의 outageId로 가린다. 서버를 다시 켜도 알림의 이벤트 키가 같아 알림 표에 두 번 들어가지 않는다.
 */
public class AiQuotaAlertService {

    private final LlmStatusPort statuses;
    private final AdminRecipientsPort admins;
    private final PublishNotificationEvent notifications;
    private final TransactionTemplate transaction;
    private final Clock clock;
    // 이미 알린 장애. 장애가 이어지는 동안 1분마다 알림을 다시 쌓지 않으려고 둔다.
    private final Set<String> sent = ConcurrentHashMap.newKeySet();

    public AiQuotaAlertService(LlmStatusPort statuses, AdminRecipientsPort admins, PublishNotificationEvent notifications,
            TransactionTemplate transaction, Clock clock) {
        this.statuses = statuses;
        this.admins = admins;
        this.notifications = notifications;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** 새로 알린 장애 수 */
    public int check() {
        return check(true);
    }

    public int check(boolean notify) {
        int alerted = 0;
        for (var status : statuses.statuses()) {
            if (!notify || status.outageId() == null) continue;
            String key = "AI_QUOTA_EXHAUSTED:" + status.provider() + ":" + status.outageId();
            if (!sent.add(key)) continue;
            long target = targetId(status.provider());
            var now = clock.instant();
            try {
                transaction.executeWithoutResult(tx -> admins.activeAdminIds().forEach(admin -> notifications.append(
                        () -> new NotificationEvent(key, Kind.AI_QUOTA_EXHAUSTED, admin, target, now, null))));
            } catch (RuntimeException failure) {
                sent.remove(key);
                throw failure;
            }
            alerted++;
        }
        return alerted;
    }

    /** 알림 문장과 이동할 곳에서 제공자를 가린다. 1은 Claude, 2는 GPT */
    static long targetId(String provider) {
        return "anthropic".equals(provider) ? 1 : 2;
    }
}
