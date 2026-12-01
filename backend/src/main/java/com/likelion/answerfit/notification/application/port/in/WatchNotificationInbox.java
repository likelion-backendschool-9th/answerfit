package com.likelion.answerfit.notification.application.port.in;

import java.util.Map;
import java.util.Set;

public interface WatchNotificationInbox {
    Version current(long memberId);
    Map<Long, Version> activeVersions(Set<Long> memberIds);

    record Version(long personal, long shared) {}
}
