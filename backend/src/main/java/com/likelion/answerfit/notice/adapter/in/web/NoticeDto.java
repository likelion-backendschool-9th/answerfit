package com.likelion.answerfit.notice.adapter.in.web;

import java.time.Instant;
import java.util.List;
import com.likelion.answerfit.notice.domain.model.NoticeData;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class NoticeDto {
    private NoticeDto() {}

    public record Write(
            @NotBlank(message = "제목을 입력해 주세요.")
            @Size(max = 200, message = "제목은 200자 이하로 입력해 주세요.") String title,
            @NotBlank(message = "본문을 입력해 주세요.")
            @Size(max = 10000, message = "본문은 10000자 이하로 입력해 주세요.") String content) {}
    public record WriteComment(
            @NotBlank(message = "댓글을 입력해 주세요.")
            @Size(max = 1000, message = "댓글은 1000자 이하로 입력해 주세요.") String content) {}
    public record Item(String id, String title, Instant createdAt, long views) {
        public static Item from(NoticeData notice) {
            return new Item(notice.id().toString(), notice.title(), notice.createdAt(), notice.views());
        }
    }
    public record Listing(List<Item> items, int page, int pages) {}
    public record Detail(Item notice, String content, List<Comment> comments) {}
    public record Comment(String id, String author, String content, Instant createdAt) {
        public static Comment from(NoticeData.Comment comment, String author) {
            return new Comment(comment.id().toString(), author, comment.content(), comment.createdAt());
        }
    }
}
