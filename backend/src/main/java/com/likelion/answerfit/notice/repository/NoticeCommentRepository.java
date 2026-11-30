package com.likelion.answerfit.notice.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import com.likelion.answerfit.notice.entity.NoticeComment;

public interface NoticeCommentRepository extends JpaRepository<NoticeComment, Long> {
    List<NoticeComment> findByNotice_IdOrderByIdAsc(long noticeId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from NoticeComment c where c.notice.id = :noticeId")
    void deleteByNotice_Id(long noticeId);
}
