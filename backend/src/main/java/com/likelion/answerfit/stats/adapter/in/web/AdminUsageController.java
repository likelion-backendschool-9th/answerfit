package com.likelion.answerfit.stats.adapter.in.web;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.stats.application.port.in.UsageStatsUseCase;
import com.likelion.answerfit.stats.application.port.in.UsageStatsUseCase.Day;
import com.likelion.answerfit.stats.application.port.in.UsageStatsUseCase.Summary;

/** 이용 통계. /api/v1/admin/**는 보안 설정에서 DB의 역할이 ADMIN인 회원만 들어온다. docs/backend/stats/README.md */
@RestController
@RequestMapping("/api/v1/admin/usage")
public class AdminUsageController {

    private final UsageStatsUseCase stats;

    public AdminUsageController(UsageStatsUseCase stats) {
        this.stats = stats;
    }

    /** range는 7·30·90일이다. 날짜는 한국 날짜(yyyy-MM-dd)다 */
    @GetMapping
    public ApiResponse<List<Day>> usage(@RequestParam(defaultValue = "30") int range) {
        return ApiResponse.ok(stats.usage(range));
    }

    /** 같은 기간을 한 묶음으로 본 재방문·전환·면접 구성·시간대 */
    @GetMapping("/summary")
    public ApiResponse<Summary> summary(@RequestParam(defaultValue = "30") int range) {
        return ApiResponse.ok(stats.summary(range));
    }
}
