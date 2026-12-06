package com.likelion.answerfit.stats.adapter.in.web;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.stats.application.port.in.QuestionStatsUseCase;
import com.likelion.answerfit.stats.application.port.in.QuestionStatsUseCase.Kind;
import com.likelion.answerfit.stats.application.port.in.QuestionStatsUseCase.Row;

/** 질문 통계. /api/v1/admin/**는 보안 설정에서 DB의 역할이 ADMIN인 회원만 들어온다. docs/backend/stats/README.md */
@RestController
@RequestMapping("/api/v1/admin/question-stats")
public class AdminQuestionStatsController {

    private final QuestionStatsUseCase stats;

    public AdminQuestionStatsController(QuestionStatsUseCase stats) {
        this.stats = stats;
    }

    /** kind는 CS·PERSONALITY·EXPERIENCE, range는 7·30·90일이다 */
    @GetMapping
    public ApiResponse<List<Row>> questions(@RequestParam(defaultValue = "CS") String kind,
            @RequestParam(defaultValue = "30") int range) {
        return ApiResponse.ok(stats.questions(kind(kind), range));
    }

    private static Kind kind(String value) {
        try {
            return Kind.valueOf(value);
        } catch (IllegalArgumentException unknown) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "알 수 없는 면접 유형이에요.");
        }
    }
}
