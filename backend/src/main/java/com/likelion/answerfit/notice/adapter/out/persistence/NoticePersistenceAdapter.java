package com.likelion.answerfit.notice.adapter.out.persistence;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.notice.application.port.out.NoticePort;
import com.likelion.answerfit.notice.domain.model.NoticeData;
import com.likelion.answerfit.notice.adapter.out.persistence.entity.Notice;
import com.likelion.answerfit.notice.adapter.out.persistence.entity.NoticeComment;
import com.likelion.answerfit.notice.adapter.out.persistence.repository.NoticeCommentRepository;
import com.likelion.answerfit.notice.adapter.out.persistence.repository.NoticeRepository;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class NoticePersistenceAdapter implements NoticePort {
    private final NoticeRepository notices;
    private final NoticeCommentRepository comments;

    public NoticeData.Page list(int requestedPage) {
        long count = notices.count();
        int pages = (int) Math.max(1, Math.min(Integer.MAX_VALUE, (count + 9) / 10));
        int page = Math.clamp(requestedPage, 1, pages);
        var result = notices.findAll(PageRequest.of(page - 1, 10, Sort.by(Sort.Direction.DESC, "createdAt", "id")));
        return new NoticeData.Page(result.map(NoticePersistenceAdapter::data).getContent(), page, pages);
    }

    public Optional<NoticeData> find(long id) {
        return notices.findById(id).map(NoticePersistenceAdapter::data);
    }

    public List<NoticeData.Comment> comments(long id) {
        return comments.findByNotice_IdOrderByIdAsc(id).stream().map(NoticePersistenceAdapter::data).toList();
    }

    public NoticeData create(String title, String content) {
        return data(notices.save(new Notice(title, content)));
    }

    public long view(long id) {
        return locked(id).recordView();
    }

    public void edit(long id, String title, String content) {
        locked(id).edit(title, content);
    }

    public void delete(long id) {
        locked(id);
        comments.deleteByNotice_Id(id);
        notices.deleteById(id);
    }

    public NoticeData.Comment comment(long id, long authorId, String content) {
        return data(comments.save(new NoticeComment(locked(id), authorId, content)));
    }

    private Notice locked(long id) {
        return notices.findForUpdate(id).orElseThrow(() -> new CustomException(ErrorCode.NOTICE_NOT_FOUND));
    }

    private static NoticeData data(Notice notice) {
        return new NoticeData(notice.getId(), notice.getTitle(), notice.getContent(), notice.getCreatedAt(), notice.getViews());
    }

    private static NoticeData.Comment data(NoticeComment comment) {
        return new NoticeData.Comment(comment.getId(), comment.getAuthorId(), comment.getContent(), comment.getCreatedAt());
    }
}
