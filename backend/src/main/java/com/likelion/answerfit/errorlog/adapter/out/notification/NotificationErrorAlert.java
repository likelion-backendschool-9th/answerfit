package com.likelion.answerfit.errorlog.adapter.out.notification;

import java.time.Instant;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.likelion.answerfit.errorlog.application.port.out.ErrorAlertPort;
import com.likelion.answerfit.notification.application.port.in.NotificationEvent;
import com.likelion.answerfit.notification.application.port.in.PublishNotificationEvent;
import com.likelion.answerfit.notification.domain.Notification.Kind;

/** 활동 중인 관리자마다 개인 알림을 쌓는다. 이벤트 키에 시를 넣어 서버를 다시 켜도 같은 시에는 한 번만 들어간다 */
public class NotificationErrorAlert implements ErrorAlertPort {

    private final JdbcTemplate jdbc;
    private final PublishNotificationEvent notifications;
    private final TransactionTemplate transaction;

    public NotificationErrorAlert(JdbcTemplate jdbc, PublishNotificationEvent notifications, TransactionTemplate transaction) {
        this.jdbc = jdbc;
        this.notifications = notifications;
        this.transaction = transaction;
    }

    @Override
    public void alert(long hour, Instant at) {
        String key = "ERROR_LOGGED:" + hour;
        transaction.executeWithoutResult(tx -> jdbc.queryForList("""
                select id from users where role = 'ADMIN' and status = 'ACTIVE' and deleted_at is null order by id
                """, Long.class).forEach(admin -> notifications.append(
                        () -> new NotificationEvent(key, Kind.ERROR_LOGGED, admin, hour, at, null))));
    }
}
