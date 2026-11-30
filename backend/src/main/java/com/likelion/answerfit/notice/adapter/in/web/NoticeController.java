package com.likelion.answerfit.notice.adapter.in.web;

import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.notice.adapter.in.web.NoticeDto;
import com.likelion.answerfit.notice.application.port.in.NoticeUseCase;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notices")
@RequiredArgsConstructor
public class NoticeController {
    private final NoticeUseCase notices;

    @GetMapping
    public ApiResponse<NoticeDto.Listing> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "1") int page) {
        var result = notices.list(memberId(jwt), page);
        return ApiResponse.ok(new NoticeDto.Listing(result.items().stream().map(NoticeDto.Item::from).toList(), result.page(), result.pages()));
    }

    @GetMapping("/{id}")
    public ApiResponse<NoticeDto.Detail> detail(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        var result = notices.detail(memberId(jwt), id);
        var comments = result.comments().stream().map(comment -> NoticeDto.Comment.from(comment,
                result.authors().getOrDefault(comment.authorId(), "탈퇴한 회원"))).toList();
        return ApiResponse.ok(new NoticeDto.Detail(NoticeDto.Item.from(result.notice()), result.notice().content(), comments));
    }

    @PostMapping("/{id}/views")
    public ApiResponse<Long> view(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return ApiResponse.ok(notices.view(memberId(jwt), id));
    }

    @PostMapping("/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<NoticeDto.Comment> comment(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
            @Valid @RequestBody NoticeDto.WriteComment input) {
        var result = notices.comment(memberId(jwt), id, input.content());
        return ApiResponse.ok(NoticeDto.Comment.from(result.comment(), result.author()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<NoticeDto.Item> create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody NoticeDto.Write input) {
        return ApiResponse.ok(NoticeDto.Item.from(notices.create(memberId(jwt), input.title(), input.content())));
    }

    @PutMapping("/{id}")
    public ApiResponse<Void> edit(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @Valid @RequestBody NoticeDto.Write input) {
        notices.edit(memberId(jwt), id, input.title(), input.content());
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        notices.delete(memberId(jwt), id);
        return ApiResponse.ok();
    }

    private static long memberId(Jwt jwt) {
        if (jwt == null) throw new CustomException(ErrorCode.UNAUTHORIZED);
        try {
            long id = Long.parseLong(jwt.getSubject());
            if (id > 0) return id;
        } catch (NumberFormatException ignored) {
            // Invalid JWT subjects cannot identify a member.
        }
        throw new CustomException(ErrorCode.UNAUTHORIZED);
    }
}
