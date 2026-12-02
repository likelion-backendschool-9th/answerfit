package com.likelion.answerfit.mypage.adapter.out.persistence.projection;

import com.likelion.answerfit.question.entity.QuestionMajor;
import com.likelion.answerfit.question.entity.QuestionStatus;

import java.time.Instant;

/** 개인 질문 조회의 DB 결과. 응답 필드 변환은 어댑터에서 처리한다. */
public record ArchiveQuestionRow(
        Long id,
        QuestionMajor major,
        String categoryName,
        String content,
        long likes,
        long memberLikes,
        Long authorId,
        QuestionStatus status,
        long memberReports,
        Instant createdAt,
        Instant reviewedAt,
        Long categoryId) {}
