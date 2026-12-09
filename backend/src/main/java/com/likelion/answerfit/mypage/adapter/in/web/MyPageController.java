package com.likelion.answerfit.mypage.adapter.in.web;

import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.mypage.application.port.in.MyPageUseCase;
import com.likelion.answerfit.mypage.domain.model.MyPageData.ArchiveQuestion;
import com.likelion.answerfit.mypage.domain.model.MyPageData.InterviewRecord;
import com.likelion.answerfit.mypage.domain.model.MyPageData.LikedAnswer;

import com.likelion.answerfit.global.search.SearchHits;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import lombok.RequiredArgsConstructor;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class MyPageController {
    private final MyPageUseCase myPage;

    private long member(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }

    @GetMapping("/api/v1/interviews/records")
    public ApiResponse<List<InterviewRecord>> records(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.ok(myPage.records(member(jwt)));
    }

    @GetMapping("/api/v1/interviews/records/search")
    public ApiResponse<SearchHits<String>> searchRecords(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "") @Size(max = 100, message = "검색어는 100자 이내로 입력해 주세요.") String q) {
        return ApiResponse.ok(myPage.searchRecords(member(jwt), q));
    }

    @GetMapping("/api/v1/members/me/questions")
    public ApiResponse<List<ArchiveQuestion>> questions(
            @AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "false") boolean liked) {
        return ApiResponse.ok(myPage.questions(member(jwt), liked));
    }

    @GetMapping("/api/v1/members/me/liked-answers")
    public ApiResponse<List<LikedAnswer>> answers(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.ok(myPage.answers(member(jwt)));
    }

    @PutMapping("/api/v1/members/me/liked-answers/{id}")
    public ApiResponse<Void> like(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive(message = "질문 ID는 양수여야 합니다.") long id) {
        myPage.likeAnswer(member(jwt), id, true);
        return ApiResponse.ok();
    }

    @DeleteMapping("/api/v1/members/me/liked-answers/{id}")
    public ApiResponse<Void> unlike(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive(message = "질문 ID는 양수여야 합니다.") long id) {
        myPage.likeAnswer(member(jwt), id, false);
        return ApiResponse.ok();
    }
}
