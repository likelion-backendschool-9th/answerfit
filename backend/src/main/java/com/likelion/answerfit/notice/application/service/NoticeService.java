package com.likelion.answerfit.notice.application.service;

import com.likelion.answerfit.audit.application.port.in.AdminAction;
import com.likelion.answerfit.audit.application.port.in.RecordAdminAction;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.notice.application.port.in.NoticeUseCase;
import com.likelion.answerfit.notice.application.port.out.NoticeMemberPort;
import com.likelion.answerfit.notice.application.port.out.NoticePort;
import com.likelion.answerfit.notice.application.port.out.NoticePublished;
import com.likelion.answerfit.notice.domain.model.NoticeData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NoticeService implements NoticeUseCase {
    private final NoticePort notices;
    private final NoticeMemberPort members;
    private final NoticePublished noticePublished;
    private final RecordAdminAction audit;

    public NoticeData.Page list(long memberId, int page) {
        member(memberId);
        return notices.list(page);
    }

    public Detail detail(long memberId, long id) {
        member(memberId);
        var notice = notices.find(id).orElseThrow(() -> new CustomException(ErrorCode.NOTICE_NOT_FOUND));
        var comments = notices.comments(id);
        var names = members.names(comments.stream().map(NoticeData.Comment::authorId).distinct().toList());
        return new Detail(notice, comments, names);
    }

    @Transactional
    public long view(long memberId, long id) {
        member(memberId);
        return notices.view(id);
    }

    @Transactional
    public NoticeData create(long memberId, String title, String content) {
        admin(memberId);
        NoticeData created = notices.create(title.strip(), content);
        noticePublished.publish(created.id(), created.createdAt());
        record(memberId, AdminAction.NOTICE_CREATE, created.id(), created.title());
        return created;
    }

    @Transactional
    public void edit(long memberId, long id, String title, String content) {
        admin(memberId);
        notices.edit(id, title.strip(), content);
        record(memberId, AdminAction.NOTICE_UPDATE, id, title.strip());
    }

    @Transactional
    public void delete(long memberId, long id) {
        admin(memberId);
        String title = notices.find(id).map(NoticeData::title).orElse(null);
        notices.delete(id);
        record(memberId, AdminAction.NOTICE_DELETE, id, title);
    }

    @Transactional
    public CommentResult comment(long memberId, long id, String content) {
        var author = member(memberId);
        return new CommentResult(notices.comment(id, author.id(), content), author.nickname());
    }

    private void record(long adminId, AdminAction action, long noticeId, String title) {
        audit.record(new RecordAdminAction.Entry(adminId, action, String.valueOf(noticeId), title, null, null));
    }

    private NoticeMemberPort.Member member(long id) {
        var user = members.find(id).orElseThrow(() -> new CustomException(ErrorCode.UNAUTHORIZED));
        if (!user.active()) throw new CustomException(ErrorCode.FORBIDDEN);
        return user;
    }

    private void admin(long id) {
        if (!member(id).admin()) throw new CustomException(ErrorCode.FORBIDDEN);
    }
}
