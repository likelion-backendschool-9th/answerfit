package com.likelion.answerfit.notification.application.port.out;

import java.util.Set;

public interface NotificationMemberPort {
    Set<Long> activeMembers(Set<Long> memberIds);
}
