package com.likelion.answerfit.mypage.application.port.in;

import com.likelion.answerfit.global.search.SearchHits;
import com.likelion.answerfit.mypage.domain.model.MyPageData.ArchiveQuestion;
import com.likelion.answerfit.mypage.domain.model.MyPageData.InterviewRecord;
import com.likelion.answerfit.mypage.domain.model.MyPageData.LikedAnswer;

import java.util.List;

public interface MyPageUseCase {
    List<InterviewRecord> records(long memberId);

    /** 제목에 검색어나 그 비슷한 말이 든 면접 기록 */
    SearchHits<String> searchRecords(long memberId, String query);

    List<ArchiveQuestion> questions(long memberId, boolean liked);

    List<LikedAnswer> answers(long memberId);

    void likeAnswer(long memberId, long questionId, boolean liked);
}
