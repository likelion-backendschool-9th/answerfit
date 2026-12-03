package com.likelion.answerfit.errorlog.adapter.in.logging;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.regex.Pattern;

import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.StackTraceElementProxy;
import ch.qos.logback.core.AppenderBase;

import com.likelion.answerfit.errorlog.application.port.out.ErrorLogStore.Entry;

/**
 * Spring의 경고·오류 로그를 메모리에 모은다. 저장은 ErrorLogWorker가 몇 초마다 묶어서 한다.
 * 로그를 남기는 스레드에서 DB를 쓰지 않으려는 것이다. 큐가 차면 새 로그를 버린다.
 */
public final class ErrorLogAppender extends AppenderBase<ILoggingEvent> {

    static final int CAPACITY = 1000;
    private static final int MAX_MESSAGE = 2000;
    private static final int MAX_EXCEPTION = 8000;
    private static final int MAX_FRAMES = 30;
    /** 저장하다 난 오류를 다시 저장하려다 끝없이 돌지 않게 이 기능의 로그는 모으지 않는다 */
    private static final String OWN_PACKAGE = "com.likelion.answerfit.errorlog";
    /** PostgreSQL 오류의 Detail·Where 등은 행 값(이메일, 답변 원문)을 담는다. 그 앞까지만 남긴다 */
    private static final Pattern SERVER_DETAIL = Pattern.compile("\\s*\\b(Detail|Where|Hint|Position|Internal Query):");
    /** Spring MVC의 "Resolved [예외: 메시지]"는 메시지에 요청 본문 조각이 섞인다. 예외 종류만 남긴다 */
    private static final Pattern RESOLVED = Pattern.compile("Resolved \\[([\\w.$]+)(?::[^\\]]*)?\\]", Pattern.DOTALL);

    private final BlockingQueue<Entry> queue = new ArrayBlockingQueue<>(CAPACITY);

    /** 루트 로거에 붙인다. 앱을 끌 때 detach로 뗀다 */
    public static ErrorLogAppender attach() {
        var context = (LoggerContext) LoggerFactory.getILoggerFactory();
        var appender = new ErrorLogAppender();
        appender.setContext(context);
        appender.setName("ERROR_LOG_" + System.identityHashCode(appender));
        appender.start();
        context.getLogger(Logger.ROOT_LOGGER_NAME).addAppender(appender);
        return appender;
    }

    public void detach() {
        var context = (LoggerContext) LoggerFactory.getILoggerFactory();
        context.getLogger(Logger.ROOT_LOGGER_NAME).detachAppender(this);
        stop();
    }

    @Override
    protected void append(ILoggingEvent event) {
        if (!event.getLevel().isGreaterOrEqual(Level.WARN) || event.getLoggerName().startsWith(OWN_PACKAGE)) return;
        queue.offer(new Entry(Instant.ofEpochMilli(event.getTimeStamp()), "BACKEND",
                event.getLevel().isGreaterOrEqual(Level.ERROR) ? "ERROR" : "WARN", event.getLoggerName(),
                cut(message(event.getFormattedMessage()), MAX_MESSAGE), exception(event.getThrowableProxy()), null, null));
    }

    public List<Entry> drain() {
        List<Entry> entries = new ArrayList<>();
        queue.drainTo(entries);
        return entries;
    }

    /**
     * 라이브러리가 예외 메시지를 로그 본문에 넣어 남기는 경우를 거른다. Hibernate SqlExceptionHelper는 PostgreSQL 오류를
     * Detail까지 본문에 넣고(Key (email)=(...), Failing row contains (...)), Spring MVC는 "Resolved [예외: 메시지]"로 남긴다
     */
    static String message(String formatted) {
        if (formatted == null) return null;
        var detail = SERVER_DETAIL.matcher(formatted);
        String kept = detail.find() ? formatted.substring(0, detail.start()) : formatted;
        return RESOLVED.matcher(kept).replaceAll("Resolved [$1]");
    }

    /** 예외 종류와 호출 위치만 남긴다. 예외 메시지에는 SQL 값이나 답변 원문이 섞일 수 있어 뺀다 */
    static String exception(IThrowableProxy proxy) {
        if (proxy == null) return null;
        var text = new StringBuilder();
        for (var current = proxy; current != null && text.length() < MAX_EXCEPTION; current = current.getCause()) {
            if (current != proxy) text.append("Caused by: ");
            text.append(current.getClassName()).append('\n');
            StackTraceElementProxy[] frames = current.getStackTraceElementProxyArray();
            int own = frames == null ? 0 : frames.length - current.getCommonFrames();
            // 원인 예외까지 보이도록 예외마다 앞쪽 호출 위치만 남긴다
            for (int i = 0; i < Math.min(own, MAX_FRAMES); i++) {
                text.append("\tat ").append(frames[i].getStackTraceElement()).append('\n');
            }
            if (own > MAX_FRAMES) text.append("\t... ").append(own - MAX_FRAMES).append(" more\n");
        }
        return cut(text.toString(), MAX_EXCEPTION);
    }

    private static String cut(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max);
    }
}
