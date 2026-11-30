package com.likelion.answerfit.notice.controller;

import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.notice.dto.NoticeDto;
import com.likelion.answerfit.notice.service.NoticeService;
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
    private final NoticeService notices;

    @GetMapping
    public ApiResponse<NoticeDto.Listing> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "1") int page) {
        return ApiResponse.ok(notices.list(memberId(jwt), page));
    }

    @GetMapping("/{id}")
    public ApiResponse<NoticeDto.Detail> detail(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return ApiResponse.ok(notices.detail(memberId(jwt), id));
    }

    @PostMapping("/{id}/views")
    public ApiResponse<Long> view(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return ApiResponse.ok(notices.view(memberId(jwt), id));
    }

    @PostMapping("/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<NoticeDto.Comment> comment(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
            @Valid @RequestBody NoticeDto.WriteComment input) {
        return ApiResponse.ok(notices.comment(memberId(jwt), id, input));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<NoticeDto.Item> create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody NoticeDto.Write input) {
        return ApiResponse.ok(notices.create(memberId(jwt), input));
    }

    @PutMapping("/{id}")
    public ApiResponse<Void> edit(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @Valid @RequestBody NoticeDto.Write input) {
        notices.edit(memberId(jwt), id, input);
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
