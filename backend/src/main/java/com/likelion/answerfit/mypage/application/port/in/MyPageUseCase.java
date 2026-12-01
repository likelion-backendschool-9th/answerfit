package com.likelion.answerfit.mypage.application.port.in;

import java.util.List;
import com.likelion.answerfit.mypage.domain.model.MyPageData.*;

public interface MyPageUseCase {
    List<InterviewRecord> records(long memberId);
    List<ArchiveQuestion> questions(long memberId, boolean liked);
    List<LikedAnswer> answers(long memberId);
    void likeAnswer(long memberId, long questionId, boolean liked);
}
