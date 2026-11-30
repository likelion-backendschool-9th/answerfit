package com.likelion.answerfit.notice.application.port.out;

import com.likelion.answerfit.notice.domain.model.NoticeData;
import java.util.List;
import java.util.Optional;

public interface NoticePort {
    NoticeData.Page list(int page);
    Optional<NoticeData> find(long id);
    List<NoticeData.Comment> comments(long id);
    NoticeData create(String title, String content);
    long view(long id);
    void edit(long id, String title, String content);
    void delete(long id);
    NoticeData.Comment comment(long id, long authorId, String content);
}
