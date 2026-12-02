package com.likelion.answerfit.mypage.application.port.out;

import java.util.List;
import com.likelion.answerfit.mypage.domain.model.MyPageData.*;

public interface MyPagePort {
    List<InterviewRecord> records(long memberId);
    List<ArchiveQuestion> questions(long memberId, boolean liked);
    List<LikedAnswer> answers(long memberId);
    boolean likeAnswer(long memberId, long questionId, boolean liked);
}
