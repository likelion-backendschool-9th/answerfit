package com.likelion.answerfit.interview.adapter.in.web;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.interview.application.port.in.PtUseCase;
import com.likelion.answerfit.interview.application.port.in.PtUseCase.PtView;

import lombok.RequiredArgsConstructor;

/** docs/backend/interview/pt.md의 API. ID는 문자열, 단계는 소문자다. */
@RestController
@RequestMapping("/api/v1/interviews/{sessionId}/pt")
@RequiredArgsConstructor
public class PtController {

    private final PtUseCase pt;

    /** 공기업 과제는 taskId·background·artifact가 있고 url·publishedAt이 null이다. */
    public record ArticleResponse(String id, String title, String summary, String press, String url, Instant publishedAt,
                                  String taskId, String background, String artifact) {}

    public record PtResponse(String phase, List<ArticleResponse> articles, String selectedArticleId, String memo,
                             Instant prepEndsAt, Instant presentationEndsAt, Instant serverTime) {
        static PtResponse of(PtView view) {
            return new PtResponse(view.phase().name().toLowerCase(Locale.ROOT),
                    view.articles().stream().map(a -> new ArticleResponse(String.valueOf(a.id()), a.title(), a.summary(),
                            a.press(), a.url(), a.publishedAt(), a.taskId(), a.background(), a.artifact())).toList(),
                    view.selectedArticleId() == null ? null : String.valueOf(view.selectedArticleId()), view.memo(),
                    view.prepEndsAt(), view.presentationEndsAt(), view.serverTime());
        }
    }

    public record SelectRequest(String articleId) {}

    public record MemoRequest(String memo) {}

    @GetMapping
    public ApiResponse<PtResponse> get(@AuthenticationPrincipal Jwt jwt, @PathVariable long sessionId) {
        var view = pt.get(member(jwt), sessionId);
        if (view == null) throw new CustomException(ErrorCode.API_NOT_FOUND, "PT 면접을 찾지 못했어요.");
        return ApiResponse.ok(PtResponse.of(view));
    }

    @PostMapping("/article")
    public ApiResponse<Void> select(@AuthenticationPrincipal Jwt jwt, @PathVariable long sessionId,
            @RequestBody SelectRequest request) {
        pt.select(member(jwt), sessionId, articleId(request.articleId()));
        return ApiResponse.ok();
    }

    @PutMapping("/memo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void memo(@AuthenticationPrincipal Jwt jwt, @PathVariable long sessionId, @RequestBody MemoRequest request) {
        pt.writeMemo(member(jwt), sessionId, request.memo());
    }

    @PostMapping("/presentation")
    public ApiResponse<PtResponse> startPresentation(@AuthenticationPrincipal Jwt jwt, @PathVariable long sessionId) {
        return ApiResponse.ok(PtResponse.of(pt.startPresentation(member(jwt), sessionId)));
    }

    private static long articleId(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException invalid) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "이 면접의 기사 후보가 아니에요.");
        }
    }

    private static long member(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
