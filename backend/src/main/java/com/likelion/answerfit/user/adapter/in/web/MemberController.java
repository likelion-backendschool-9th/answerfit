package com.likelion.answerfit.user.adapter.in.web;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;
import com.likelion.answerfit.user.application.port.in.UsageUseCase;
import com.likelion.answerfit.user.application.port.in.WithdrawUseCase;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/members")
@RequiredArgsConstructor
public class MemberController {

    private final MemberUseCase memberUseCase;
    private final UsageUseCase usageUseCase;
    private final WithdrawUseCase withdrawUseCase;

    /** 토큰의 subject가 회원 id다 */
    @GetMapping("/me")
    public ApiResponse<MemberResponse> me(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.ok(MemberResponse.from(memberUseCase.getMe(Long.valueOf(jwt.getSubject()))));
    }

    /** 남은 면접 횟수(계정당). docs/backend/user/interview-limit.md */
    @GetMapping("/me/usage")
    public ApiResponse<UsageUseCase.UsageView> usage(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.ok(usageUseCase.getUsage(Long.valueOf(jwt.getSubject())));
    }

    /** 탈퇴. 발급된 토큰은 그대로지만 탈퇴한 회원이라 이후 요청은 401이다 */
    @DeleteMapping("/me")
    public ApiResponse<Void> withdraw(@AuthenticationPrincipal Jwt jwt) {
        withdrawUseCase.withdraw(Long.valueOf(jwt.getSubject()));
        return ApiResponse.ok();
    }
}
