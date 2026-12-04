package com.likelion.answerfit.audit.adapter.in.web;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.likelion.answerfit.audit.application.port.in.AdminAction;
import com.likelion.answerfit.audit.application.port.in.AdminAuditUseCase;
import com.likelion.answerfit.audit.application.port.in.AdminAuditUseCase.Item;
import com.likelion.answerfit.audit.application.port.in.AdminAuditUseCase.Query;
import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;

/** 관리자 이력. /api/v1/admin/**는 보안 설정에서 DB의 역할이 ADMIN인 회원만 들어온다. docs/backend/audit/README.md */
@RestController
@RequestMapping("/api/v1/admin/audit-logs")
public class AdminAuditController {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final AdminAuditUseCase audits;

    public AdminAuditController(AdminAuditUseCase audits) {
        this.audits = audits;
    }

    /** actorId·action을 비우면 모두 본다. from·to는 서울 날짜(yyyy-MM-dd)이고 to 날짜를 포함한다 */
    @GetMapping
    public ApiResponse<PageResponse> search(@RequestParam(required = false) String actorId,
            @RequestParam(required = false) String action, @RequestParam(required = false) String from,
            @RequestParam(required = false) String to, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "50") int pageSize) {
        Instant start = blank(from) ? null : date(from).atStartOfDay(SEOUL).toInstant();
        Instant end = blank(to) ? null : date(to).plusDays(1).atStartOfDay(SEOUL).toInstant();
        var result = audits.search(new Query(actor(actorId), action(action), start, end, page, pageSize));
        return ApiResponse.ok(new PageResponse(result.items().stream().map(ItemResponse::from).toList(), result.page(),
                result.pageSize(), result.totalCount(), result.totalPages()));
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static Long actor(String value) {
        if (blank(value)) return null;
        if (!value.matches("[1-9][0-9]{0,18}")) throw new CustomException(ErrorCode.INVALID_INPUT, "actorId는 회원 ID예요.");
        return Long.valueOf(value);
    }

    private static AdminAction action(String value) {
        if (blank(value)) return null;
        try {
            return AdminAction.valueOf(value);
        } catch (IllegalArgumentException unknown) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "알 수 없는 조치예요.");
        }
    }

    private static LocalDate date(String value) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException invalid) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "날짜는 yyyy-MM-dd 형식이에요.");
        }
    }

    /** id·actorId는 문자열이다(자바스크립트 숫자 범위) */
    public record ItemResponse(String id, Instant at, String actorId, String actor, String action, String targetId,
            String target, String reason, String detail) {

        static ItemResponse from(Item item) {
            return new ItemResponse(String.valueOf(item.id()), item.at(), String.valueOf(item.actorId()), item.actor(),
                    item.action().name(), item.targetId(), item.target(), item.reason(), item.detail());
        }
    }

    public record PageResponse(List<ItemResponse> items, int page, int pageSize, long totalCount, int totalPages) {
    }
}
