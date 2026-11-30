package com.likelion.answerfit.notice.application.port.in;

import com.likelion.answerfit.notice.domain.model.NoticeData;
import java.util.List;
import java.util.Map;

public interface NoticeUseCase {
    record Detail(NoticeData notice, List<NoticeData.Comment> comments, Map<Long, String> authors) {}
    record CommentResult(NoticeData.Comment comment, String author) {}
    NoticeData.Page list(long memberId, int page);
    Detail detail(long memberId, long id);
    long view(long memberId, long id);
    NoticeData create(long memberId, String title, String content);
    void edit(long memberId, long id, String title, String content);
    void delete(long memberId, long id);
    CommentResult comment(long memberId, long id, String content);
}
