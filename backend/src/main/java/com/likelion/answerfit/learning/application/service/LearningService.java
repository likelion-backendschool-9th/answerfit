package com.likelion.answerfit.learning.application.service;

import java.time.LocalDate;
import java.time.ZoneId;
import com.likelion.answerfit.learning.application.port.in.LearningUseCase;
import com.likelion.answerfit.learning.application.port.out.LearningPort;
import com.likelion.answerfit.learning.domain.model.Learning;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LearningService implements LearningUseCase {
    private final LearningPort learning;
    private final MemberUseCase members;

    public Learning get(long memberId) {
        if (members.getMe(memberId).isSuspended()) throw new CustomException(ErrorCode.SUSPENDED);
        return Learning.summarize(learning.attempts(memberId), learning.completed(memberId), LocalDate.now(ZoneId.of("Asia/Seoul")));
    }
}
