package com.likelion.answerfit.notice.application.port.out;

import java.time.Instant;

@FunctionalInterface
public interface NoticePublished {
    void publish(long id, Instant occurredAt);
}
