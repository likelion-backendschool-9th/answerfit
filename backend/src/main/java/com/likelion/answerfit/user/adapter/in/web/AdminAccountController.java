package com.likelion.answerfit.user.adapter.in.web;

import java.security.Principal;
import java.time.LocalDate;
import java.util.List;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.AdminAccountUseCase;
import com.likelion.answerfit.user.application.port.in.AdminAccountUseCase.AdminAccountView;
import com.likelion.answerfit.user.domain.model.KoreanDate;

import lombok.RequiredArgsConstructor;

/**
 * 관리자 계정 지정·해제. /api/v1/admin/**는 보안 설정에서 DB의 역할이 ADMIN인 회원만 들어온다.
 * docs/backend/user/admin-roles.md
 */
@RestController
@RequestMapping("/api/v1/admin/admins")
@RequiredArgsConstructor
public class AdminAccountController {

    private final AdminAccountUseCase adminAccountUseCase;

    @GetMapping
    public ApiResponse<List<AdminResponse>> admins(Principal principal) {
        Long me = Long.valueOf(principal.getName());
        return ApiResponse.ok(adminAccountUseCase.admins().stream().map(view -> AdminResponse.from(view, me)).toList());
    }

    @PostMapping
    public ApiResponse<Void> grant(Principal principal, @RequestBody GrantRequest request) {
        adminAccountUseCase.grant(Long.valueOf(principal.getName()), request.email());
        return ApiResponse.ok();
    }

    @DeleteMapping("/{memberId}")
    public ApiResponse<Void> revoke(Principal principal, @PathVariable String memberId) {
        if (!memberId.matches("[1-9][0-9]{0,18}")) {
            throw new CustomException(ErrorCode.USER_NOT_FOUND);
        }
        adminAccountUseCase.revoke(Long.valueOf(principal.getName()), Long.valueOf(memberId));
        return ApiResponse.ok();
    }

    public record GrantRequest(String email) {
    }

    /** id는 문자열, grantedOn은 한국 시간 YYYY-MM-DD. 지정 기록이 없으면 grantedOn·grantedBy가 null이다. self는 요청한 관리자 자신인지다 */
    public record AdminResponse(String id, String nickname, String email, String grantedOn, String grantedBy, boolean self) {

        static AdminResponse from(AdminAccountView view, Long me) {
            String grantedOn = view.grantedAt() == null ? null : LocalDate.ofInstant(view.grantedAt(), KoreanDate.ZONE).toString();
            return new AdminResponse(view.id().toString(), view.nickname(), view.email(), grantedOn, view.grantedBy(),
                    view.id().equals(me));
        }
    }
}
