package com.likelion.answerfit.mypage.application.service;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.mypage.application.port.in.MyPageUseCase;
import com.likelion.answerfit.mypage.application.port.out.MyPagePort;
import com.likelion.answerfit.mypage.domain.model.MyPageData.ArchiveQuestion;
import com.likelion.answerfit.mypage.domain.model.MyPageData.InterviewRecord;
import com.likelion.answerfit.mypage.domain.model.MyPageData.LikedAnswer;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MyPageService implements MyPageUseCase {
    private final MyPagePort data;
    private final MemberUseCase members;

    private void requireMember(long memberId) {
        if (members.getMe(memberId).isSuspended()) throw new CustomException(ErrorCode.SUSPENDED);
    }

    public List<InterviewRecord> records(long memberId) {
        requireMember(memberId);
        return data.records(memberId);
    }

    public List<ArchiveQuestion> questions(long memberId, boolean liked) {
        requireMember(memberId);
        return data.questions(memberId, liked);
    }

    public List<LikedAnswer> answers(long memberId) {
        requireMember(memberId);
        return data.answers(memberId);
    }

    @Transactional
    public void likeAnswer(long memberId, long questionId, boolean liked) {
        requireMember(memberId);
        if (!data.likeAnswer(memberId, questionId, liked))
            throw new CustomException(ErrorCode.FORBIDDEN);
    }
}
