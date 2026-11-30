package com.likelion.answerfit.notice.dto;

import java.time.Instant;
import java.util.List;
import com.likelion.answerfit.notice.entity.Notice;
import com.likelion.answerfit.notice.entity.NoticeComment;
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
        public static Item from(Notice notice) {
            return new Item(notice.getId().toString(), notice.getTitle(), notice.getCreatedAt(), notice.getViews());
        }
    }
    public record Listing(List<Item> items, int page, int pages) {}
    public record Detail(Item notice, String content, List<Comment> comments) {}
    public record Comment(String id, String author, String content, Instant createdAt) {
        public static Comment from(NoticeComment comment, String author) {
            return new Comment(comment.getId().toString(), author, comment.getContent(), comment.getCreatedAt());
        }
    }
}
