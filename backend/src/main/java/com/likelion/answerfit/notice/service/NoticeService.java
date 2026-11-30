package com.likelion.answerfit.notice.service;

import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.notice.dto.NoticeDto;
import com.likelion.answerfit.notice.entity.Notice;
import com.likelion.answerfit.notice.entity.NoticeComment;
import com.likelion.answerfit.notice.repository.NoticeCommentRepository;
import com.likelion.answerfit.notice.repository.NoticeRepository;
import com.likelion.answerfit.user.entity.Role;
import com.likelion.answerfit.user.entity.User;
import com.likelion.answerfit.user.entity.UserStatus;
import com.likelion.answerfit.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NoticeService {
    private static final int PAGE_SIZE = 10;
    private static final Sort NEWEST = Sort.by(Sort.Direction.DESC, "createdAt", "id");

    private final NoticeRepository notices;
    private final NoticeCommentRepository comments;
    private final UserRepository users;

    public NoticeDto.Listing list(long memberId, int requestedPage) {
        requireMember(memberId);
        long count = notices.count();
        int pages = (int) Math.max(1, Math.min(Integer.MAX_VALUE, (count + PAGE_SIZE - 1) / PAGE_SIZE));
        int page = Math.clamp(requestedPage, 1, pages);
        var items = notices.findAll(PageRequest.of(page - 1, PAGE_SIZE, NEWEST)).map(NoticeDto.Item::from);
        return new NoticeDto.Listing(items.getContent(), page, pages);
    }

    public NoticeDto.Detail detail(long memberId, long id) {
        requireMember(memberId);
        Notice notice = notices.findById(id).orElseThrow(NoticeService::missing);
        var entries = comments.findByNotice_IdOrderByIdAsc(id);
        Map<Long, String> authors = users.findAllById(entries.stream().map(NoticeComment::getAuthorId).distinct().toList())
                .stream().collect(Collectors.toMap(User::getId, User::getNickname));
        return new NoticeDto.Detail(NoticeDto.Item.from(notice), notice.getContent(), entries.stream()
                .map(comment -> NoticeDto.Comment.from(comment, authors.getOrDefault(comment.getAuthorId(), "탈퇴한 회원")))
                .toList());
    }

    @Transactional
    public long view(long memberId, long id) {
        requireMember(memberId);
        return notices.findForUpdate(id).orElseThrow(NoticeService::missing).recordView();
    }

    @Transactional
    public NoticeDto.Item create(long memberId, NoticeDto.Write input) {
        requireAdmin(memberId);
        return NoticeDto.Item.from(notices.save(new Notice(input.title().strip(), input.content())));
    }

    @Transactional
    public void edit(long memberId, long id, NoticeDto.Write input) {
        requireAdmin(memberId);
        notices.findForUpdate(id).orElseThrow(NoticeService::missing).edit(input.title().strip(), input.content());
    }

    @Transactional
    public void delete(long memberId, long id) {
        requireAdmin(memberId);
        Notice notice = notices.findForUpdate(id).orElseThrow(NoticeService::missing);
        comments.deleteByNotice_Id(id);
        notices.deleteById(notice.getId());
    }

    @Transactional
    public NoticeDto.Comment comment(long memberId, long id, NoticeDto.WriteComment input) {
        User author = requireMember(memberId);
        Notice notice = notices.findForUpdate(id).orElseThrow(NoticeService::missing);
        return NoticeDto.Comment.from(comments.save(new NoticeComment(notice, author.getId(), input.content())), author.getNickname());
    }

    private User requireMember(long id) {
        User user = users.findActiveById(id).orElseThrow(() -> new CustomException(ErrorCode.UNAUTHORIZED));
        if (user.getStatus() != UserStatus.ACTIVE) throw new CustomException(ErrorCode.FORBIDDEN);
        return user;
    }

    private void requireAdmin(long id) {
        if (requireMember(id).getRole() != Role.ADMIN) throw new CustomException(ErrorCode.FORBIDDEN);
    }

    private static CustomException missing() {
        return new CustomException(ErrorCode.NOTICE_NOT_FOUND);
    }
}
