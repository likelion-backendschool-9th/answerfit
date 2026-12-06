package com.likelion.answerfit.errorlog.application.port.out;

import java.time.Instant;

/** 새 ERROR를 관리자 전원에게 알린다. hour는 epoch 시간으로, 같은 시에 다시 불려도 알림은 한 번만 쌓인다 */
@FunctionalInterface
public interface ErrorAlertPort {

    void alert(long hour, Instant at);
}
