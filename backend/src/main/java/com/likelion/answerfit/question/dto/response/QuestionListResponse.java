package com.likelion.answerfit.question.dto.response;

import java.util.List;
import java.util.Map;

import com.likelion.answerfit.question.entity.QuestionMajor;
import com.likelion.answerfit.question.entity.QuestionStatus;

public record QuestionListResponse(
        List<Item> items,
        long totalCount,
        int page,
        int pageSize,
        long totalPages,
        Map<QuestionMajor, Long> majorCounts,
        // 검색어를 사전의 이 말로 넓혀 찾았다. 넓히지 않았으면 null
        String interpretedKeyword
) {

    public QuestionListResponse {
        items = List.copyOf(items);
        majorCounts = Map.copyOf(majorCounts);
    }

    public record Item(
            String id,
            QuestionMajor major,
            CategoryItem category,
            String content,
            QuestionStatus status,
            long likeCount,
            boolean isLiked,
            boolean isMine,
            boolean isReported
    ) {
    }

    public record CategoryItem(String id, String name) {
    }
}
