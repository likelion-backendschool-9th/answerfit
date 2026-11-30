package com.likelion.answerfit.notice.adapter.out.persistence.repository;

import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import com.likelion.answerfit.notice.adapter.out.persistence.entity.Notice;

public interface NoticeRepository extends JpaRepository<Notice, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select n from Notice n where n.id = :id")
    Optional<Notice> findForUpdate(long id);
}
