package com.likelion.answerfit.user.adapter.in.web;

import java.security.Principal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.AdminMemberUseCase;
import com.likelion.answerfit.user.application.port.in.AdminMemberView;
import com.likelion.answerfit.user.application.port.in.MemberSummaryView;

import lombok.RequiredArgsConstructor;

import tools.jackson.databind.JsonNode;

/**
 * 관리자 회원 관리. /api/v1/admin/**는 보안 설정에서 DB의 역할이 ADMIN인 회원만 들어온다.
 * docs/backend/user/admin-members.md
 */
@RestController
@RequestMapping("/api/v1/admin/members")
@RequiredArgsConstructor
public class AdminMemberController {

    private final AdminMemberUseCase adminMemberUseCase;

    @GetMapping
    public ApiResponse<List<MemberResponse>> members() {
        return ApiResponse.ok(adminMemberUseCase.members().stream().map(MemberResponse::from).toList());
    }

    @GetMapping("/summary")
    public ApiResponse<MemberSummaryView> summary() {
        return ApiResponse.ok(adminMemberUseCase.summary());
    }

    @PutMapping("/{memberId}/suspension")
    public ApiResponse<Void> suspend(Principal principal, @PathVariable String memberId, @RequestBody SuspensionRequest request) {
        adminMemberUseCase.suspend(Long.valueOf(principal.getName()), id(memberId), releaseOn(request.releaseOn()),
                request.reason());
        return ApiResponse.ok();
    }

    @DeleteMapping("/{memberId}/suspension")
    public ApiResponse<Void> release(Principal principal, @PathVariable String memberId) {
        adminMemberUseCase.release(Long.valueOf(principal.getName()), id(memberId));
        return ApiResponse.ok();
    }

    @PutMapping("/{memberId}/interview-limit")
    public ApiResponse<Void> changeInterviewLimit(Principal principal, @PathVariable String memberId,
            @RequestBody InterviewLimitRequest request) {
        adminMemberUseCase.changeInterviewLimit(Long.valueOf(principal.getName()), id(memberId), interviewLimit(request.interviewLimit()), Boolean.TRUE.equals(request.unlimited()));
        return ApiResponse.ok();
    }

    private static Integer interviewLimit(JsonNode value) {
        if (value == null || value.isNull()) return null;
        if (!value.isIntegralNumber() || !value.canConvertToInt()) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "면접 한도는 0~100 사이의 정수로 보내 주세요.");
        }
        return value.intValue();
    }

    private static Long id(String value) {
        if (value == null || !value.matches("[1-9][0-9]{0,18}")) {
            throw new CustomException(ErrorCode.USER_NOT_FOUND);
        }
        return Long.valueOf(value);
    }

    private static LocalDate releaseOn(String value) {
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "정지가 풀리는 날은 YYYY-MM-DD로 보내 주세요.");
        }
    }

    /** unlimited가 true면 무제한. 아니고 interviewLimit이 null이면 기본값으로 돌아간다 */
    public record InterviewLimitRequest(JsonNode interviewLimit, Boolean unlimited) {
    }

    /** releaseOn이 null이면 영구 정지 */
    public record SuspensionRequest(String releaseOn, String reason) {
    }

    /** 프론트 AdminMember 형식. id는 문자열, provider는 local·kakao·google·github, 날짜는 YYYY-MM-DD */
    public record MemberResponse(String id, String nickname, String email, String provider, String joinedOn,
            String lastSeenOn, long interviews, long questions, SuspensionResponse suspension,
            Integer interviewLimit, boolean customInterviewLimit) {

        static MemberResponse from(AdminMemberView view) {
            var suspension = view.suspension();
            return new MemberResponse(view.id().toString(), view.nickname(), view.email(),
                    view.loginProvider() == null ? "local" : view.loginProvider().name().toLowerCase(Locale.ROOT),
                    view.joinedOn().toString(), view.lastSeenOn().toString(), view.interviews(), view.questions(),
                    suspension == null ? null : new SuspensionResponse(
                            suspension.releaseOn() == null ? null : suspension.releaseOn().toString(), suspension.reason()),
                    view.interviewLimit(), view.customInterviewLimit());
        }
    }

    public record SuspensionResponse(String releaseOn, String reason) {
    }
}
