package com.likelion.answerfit.notification.adapter.in.web;

import java.nio.ByteBuffer;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.global.exception.ErrorResponse;
import com.likelion.answerfit.notification.application.port.in.NotificationInboxUseCase;
import com.likelion.answerfit.notification.application.port.in.NotificationInboxUseCase.Cursor;
import com.likelion.answerfit.notification.application.port.in.NotificationInboxUseCase.Rejected;
import com.likelion.answerfit.notification.domain.Notification;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "answerfit.notification.enabled", havingValue = "true")
class NotificationController {
    private static final int CURSOR_BYTES = Long.BYTES + Integer.BYTES + Long.BYTES;
    private final NotificationInboxUseCase inbox;
    private final NotificationStreams streams;

    @GetMapping
    ApiResponse<ListResponse> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") int limit) {
        var page = inbox.list(memberId(jwt), decode(cursor), limit);
        return ApiResponse.ok(new ListResponse(page.items().stream().map(Item::from).toList(),
                page.unreadCount(), encode(page.nextCursor())));
    }

    @PatchMapping("/{id}/read")
    ApiResponse<ReadResponse> read(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        var result = inbox.read(memberId(jwt), id);
        return ApiResponse.ok(new ReadResponse(Long.toString(result.id()), result.readAt(), result.unreadCount()));
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    ResponseEntity<SseEmitter> stream(@AuthenticationPrincipal Jwt jwt) {
        long member = memberId(jwt);
        return ResponseEntity.ok().contentType(MediaType.TEXT_EVENT_STREAM)
                .header("Cache-Control", "no-cache, no-transform").header("X-Accel-Buffering", "no")
                .body(streams.open(member, jwt.getExpiresAt()));
    }

    @ExceptionHandler(Rejected.class)
    ResponseEntity<ApiResponse<Void>> rejected(Rejected error, HttpServletRequest request) {
        ErrorCode code = switch (error.failure()) {
            case FORBIDDEN -> ErrorCode.FORBIDDEN;
            case NOT_FOUND -> ErrorCode.NOTIFICATION_NOT_FOUND;
            case INVALID_INPUT -> ErrorCode.INVALID_INPUT;
        };
        return failure(new CustomException(code), request);
    }

    @ExceptionHandler(CustomException.class)
    ResponseEntity<ApiResponse<Void>> failure(CustomException error, HttpServletRequest request) {
        ErrorCode code = error.getErrorCode();
        return ResponseEntity.status(code.getHttpStatus()).contentType(MediaType.APPLICATION_JSON)
                .body(ApiResponse.fail(new ErrorResponse(request.getRequestURI(), code)));
    }

    private static Cursor decode(String cursor) {
        if (cursor == null) return null;
        try {
            if (cursor.length() != 27) throw new IllegalArgumentException();
            byte[] bytes = Base64.getUrlDecoder().decode(cursor);
            if (bytes.length != CURSOR_BYTES) throw new IllegalArgumentException();
            ByteBuffer input = ByteBuffer.wrap(bytes);
            long seconds = input.getLong();
            int nano = input.getInt();
            long id = input.getLong();
            // Keep cursors inside the persisted timestamp range and at PostgreSQL precision.
            if (seconds < 0 || seconds > 253402300799L || nano < 0 || nano > 999_999_999 || nano % 1000 != 0 || id <= 0) {
                throw new IllegalArgumentException();
            }
            return new Cursor(Instant.ofEpochSecond(seconds, nano), id);
        } catch (IllegalArgumentException | DateTimeException invalid) {
            throw new CustomException(ErrorCode.INVALID_INPUT);
        }
    }

    private static String encode(Cursor cursor) {
        if (cursor == null) return null;
        ByteBuffer bytes = ByteBuffer.allocate(CURSOR_BYTES).putLong(cursor.occurredAt().getEpochSecond())
                .putInt(cursor.occurredAt().getNano()).putLong(cursor.id());
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.array());
    }

    private static long memberId(Jwt jwt) {
        if (jwt != null) {
            try {
                long id = Long.parseLong(jwt.getSubject());
                if (id > 0) return id;
            } catch (NumberFormatException ignored) {
                // No member can be identified from this subject.
            }
        }
        throw new CustomException(ErrorCode.UNAUTHORIZED);
    }

    record ListResponse(List<Item> items, long unreadCount, String nextCursor) {}
    record ReadResponse(String id, Instant readAt, long unreadCount) {}
    record Item(String id, String content, String href, Instant createdAt, Instant readAt) {
        static Item from(Notification source) {
            String href = switch (source.kind()) {
                case NOTICE_PUBLISHED -> "/notices";
                case QUESTION_APPROVED, QUESTION_REJECTED -> "/my/questions";
                case REPORT_DISMISSED, REPORT_QUESTION_HIDDEN, REPORT_QUESTION_DELETED -> "/archive";
                case VIDEO_EXPIRING, VIDEO_DELETED -> "/my/interviews";
                case ANALYSIS_COMPLETED -> "/interviews/" + source.targetId() + "/result";
                case AI_QUOTA_EXHAUSTED -> "/admin/ai-tokens";
                case ERROR_LOGGED -> "/admin/error-logs";
                // 한 줄 글이라 열어 볼 곳이 없다. 누르면 읽음만 표시한다
                case ADMIN_MESSAGE -> null;
            };
            return new Item(Long.toString(source.id()), source.content(), href, source.occurredAt(), source.readAt());
        }
    }
}
