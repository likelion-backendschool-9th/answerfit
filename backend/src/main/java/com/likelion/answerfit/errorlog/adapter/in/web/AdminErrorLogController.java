package com.likelion.answerfit.errorlog.adapter.in.web;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.likelion.answerfit.errorlog.application.port.in.ErrorLogUseCase;
import com.likelion.answerfit.errorlog.application.port.in.ErrorLogUseCase.Item;
import com.likelion.answerfit.errorlog.application.port.in.ErrorLogUseCase.Query;
import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;

/** 관리자 오류 로그. /api/v1/admin/** 은 SecurityConfig가 관리자만 들인다 */
@RestController
@RequestMapping("/api/v1/admin/error-logs")
public class AdminErrorLogController {

    /** 날짜 필터는 서울 날짜로 받는다 */
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final ErrorLogUseCase logs;

    public AdminErrorLogController(ErrorLogUseCase logs) {
        this.logs = logs;
    }

    /** level·source를 비우면 모두 본다. from·to는 서울 날짜(yyyy-MM-dd)이고 to 날짜를 포함한다 */
    @GetMapping
    public ApiResponse<PageResponse> search(@RequestParam(required = false) String level,
            @RequestParam(required = false) String source, @RequestParam(required = false) String from,
            @RequestParam(required = false) String to, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "50") int pageSize) {
        Instant start = from == null || from.isBlank() ? null : date(from).atStartOfDay(SEOUL).toInstant();
        Instant end = to == null || to.isBlank() ? null : date(to).plusDays(1).atStartOfDay(SEOUL).toInstant();
        var result = logs.search(new Query(blankToNull(level), blankToNull(source), start, end, page, pageSize));
        return ApiResponse.ok(new PageResponse(result.items(), result.page(), result.pageSize(), result.totalCount(),
                result.totalPages()));
    }

    private static LocalDate date(String value) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException invalid) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "날짜는 yyyy-MM-dd 형식이에요.");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    public record PageResponse(List<Item> items, int page, int pageSize, long totalCount, int totalPages) {
    }
}
