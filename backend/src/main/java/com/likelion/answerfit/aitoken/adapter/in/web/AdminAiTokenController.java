package com.likelion.answerfit.aitoken.adapter.in.web;

import java.math.BigDecimal;
import java.security.Principal;
import java.util.List;
import java.util.Locale;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.likelion.answerfit.aitoken.application.port.in.AiTokenUseCase;
import com.likelion.answerfit.aitoken.application.port.in.AiTokenUseCase.Range;
import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;

/** 관리자 AI 토큰 관리. /api/v1/admin/** 은 SecurityConfig가 관리자만 들인다 */
@RestController
@RequestMapping("/api/v1/admin/ai-tokens")
public class AdminAiTokenController {

    private final AiTokenUseCase tokens;

    public AdminAiTokenController(AiTokenUseCase tokens) {
        this.tokens = tokens;
    }

    @GetMapping
    public ApiResponse<OverviewResponse> overview(@RequestParam(defaultValue = "week") String range) {
        Range parsed = switch (range) {
            case "week" -> Range.WEEK;
            case "month" -> Range.MONTH;
            case "quarter" -> Range.QUARTER;
            default -> throw new CustomException(ErrorCode.INVALID_INPUT, "range는 week·month·quarter 중 하나예요.");
        };
        var overview = tokens.overview(parsed);
        return ApiResponse.ok(new OverviewResponse(overview.range().name().toLowerCase(Locale.ROOT), overview.providers(),
                overview.usage()));
    }

    @PutMapping("/{provider}/budget")
    public ApiResponse<Void> changeBudget(Principal principal, @PathVariable String provider, @RequestBody BudgetRequest request) {
        tokens.changeBudget(Long.parseLong(principal.getName()), provider, request.monthlyBudgetUsd());
        return ApiResponse.ok();
    }

    @PutMapping("/active-provider")
    public ApiResponse<Void> changeActiveProvider(Principal principal, @RequestBody ActiveProviderRequest request) {
        tokens.changeActiveProvider(Long.parseLong(principal.getName()), request.provider());
        return ApiResponse.ok();
    }

    public record OverviewResponse(String range, List<AiTokenUseCase.ProviderView> providers, AiTokenUseCase.Usage usage) {
    }

    public record ActiveProviderRequest(String provider) {
    }

    /** null이면 예산을 지운다 */
    public record BudgetRequest(BigDecimal monthlyBudgetUsd) {
    }
}
