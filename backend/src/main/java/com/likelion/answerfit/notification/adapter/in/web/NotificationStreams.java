package com.likelion.answerfit.notification.adapter.in.web;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.notification.application.port.in.WatchNotificationInbox;
import com.likelion.answerfit.notification.application.port.in.WatchNotificationInbox.Version;

public final class NotificationStreams {
    private static final int MAX_CONNECTIONS = 300;
    private static final int MAX_PER_MEMBER = 5;
    private static final Duration MAX_AGE = Duration.ofMinutes(10);
    private static final Duration HEARTBEAT = Duration.ofSeconds(15);

    private final Set<Connection> connections = ConcurrentHashMap.newKeySet();
    private final WatchNotificationInbox watch;
    private final Clock clock;

    public NotificationStreams(WatchNotificationInbox watch, Clock clock) {
        this.watch = watch;
        this.clock = clock;
    }

    public synchronized SseEmitter open(long member, Instant tokenExpiry) {
        Instant now = clock.instant();
        if (tokenExpiry == null || !now.isBefore(tokenExpiry)) throw new CustomException(ErrorCode.UNAUTHORIZED);
        if (connections.size() >= MAX_CONNECTIONS || connections.stream().filter(c -> c.member == member).count() >= MAX_PER_MEMBER) {
            throw new CustomException(ErrorCode.NOTIFICATION_STREAM_BUSY);
        }
        Version version = watch.current(member);
        Instant deadline = tokenExpiry.isBefore(now.plus(MAX_AGE)) ? tokenExpiry : now.plus(MAX_AGE);
        var emitter = new SseEmitter(Math.max(1, Duration.between(now, deadline).toMillis()));
        var connection = new Connection(member, deadline, emitter, version, now);
        emitter.onCompletion(() -> connections.remove(connection));
        emitter.onTimeout(() -> close(connection));
        emitter.onError(error -> connections.remove(connection));
        send(connection, SseEmitter.event().name("ready").data("").reconnectTime(3000), now);
        connections.add(connection);
        return emitter;
    }

    @Scheduled(fixedDelayString = "${answerfit.notification.stream-delay-ms:2000}")
    public void poll() {
        Instant now = clock.instant();
        var snapshot = Set.copyOf(connections);
        var members = new HashSet<Long>();
        for (var connection : snapshot) {
            if (now.isBefore(connection.deadline)) members.add(connection.member);
            else close(connection);
        }

        var versions = watch.activeVersions(members);
        for (var connection : snapshot) {
            if (!connections.contains(connection)) continue;
            var version = versions.get(connection.member);
            if (version == null) {
                close(connection);
            } else if (!version.equals(connection.version)) {
                send(connection, SseEmitter.event().name("notifications.changed").data(""), now);
                connection.version = version;
            } else if (!now.isBefore(connection.lastSent.plus(HEARTBEAT))) {
                send(connection, SseEmitter.event().comment("heartbeat"), now);
            }
        }
    }

    private void send(Connection connection, SseEmitter.SseEventBuilder event, Instant now) {
        try {
            connection.emitter.send(event);
            connection.lastSent = now;
        } catch (IOException | IllegalStateException disconnected) {
            connections.remove(connection);
        }
    }

    private void close(Connection connection) {
        if (connections.remove(connection)) connection.emitter.complete();
    }

    private static final class Connection {
        final long member;
        final Instant deadline;
        final SseEmitter emitter;
        Version version;
        Instant lastSent;

        Connection(long member, Instant deadline, SseEmitter emitter, Version version, Instant lastSent) {
            this.member = member;
            this.deadline = deadline;
            this.emitter = emitter;
            this.version = version;
            this.lastSent = lastSent;
        }
    }
}
