package com.likelion.answerfit.notice.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import com.likelion.answerfit.notice.entity.NoticeComment;

public interface NoticeCommentRepository extends JpaRepository<NoticeComment, Long> {
    List<NoticeComment> findByNotice_IdOrderByIdAsc(long noticeId);

    void deleteByNotice_Id(long noticeId);
}
