package com.likelion.answerfit.question.repository;

import com.likelion.answerfit.global.search.SearchKeyword;
import com.likelion.answerfit.question.dto.QuestionSort;
import com.likelion.answerfit.question.entity.QuestionMajor;

public record QuestionSearchCondition(
        QuestionMajor major,
        Long categoryId,
        SearchKeyword keyword,
        boolean likedOnly,
        QuestionSort sort,
        long userId
) {
}
