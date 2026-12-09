package com.likelion.answerfit.mypage.application.port.out;

import com.likelion.answerfit.mypage.domain.model.MyPageData.ArchiveQuestion;
import com.likelion.answerfit.mypage.domain.model.MyPageData.InterviewRecord;
import com.likelion.answerfit.mypage.domain.model.MyPageData.LikedAnswer;

import java.util.List;

public interface MyPagePort {
    List<InterviewRecord> records(long memberId);

    List<ArchiveQuestion> questions(long memberId, boolean liked);

    List<LikedAnswer> answers(long memberId);

    boolean likeAnswer(long memberId, long questionId, boolean liked);
}
