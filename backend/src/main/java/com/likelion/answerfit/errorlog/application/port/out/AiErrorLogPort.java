package com.likelion.answerfit.errorlog.application.port.out;

import java.util.List;

import com.likelion.answerfit.errorlog.application.port.out.ErrorLogStore.Entry;

/** AI 서버가 메모리에 모아 둔 최근 경고·오류. AI 서버는 DB에 연결하지 않아 Spring이 읽어 저장한다 */
public interface AiErrorLogPort {

    /** bootId·after 뒤의 로그. AI 서버를 다시 띄웠으면 남아 있는 로그를 모두 준다. 읽지 못하면 AiErrorLogUnavailable */
    List<Entry> after(String bootId, long after);

    final class AiErrorLogUnavailable extends RuntimeException {

        public AiErrorLogUnavailable() {
            super("AI 서버 오류 로그를 읽지 못했어요.");
        }
    }
}
