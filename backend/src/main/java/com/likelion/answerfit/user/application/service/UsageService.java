package com.likelion.answerfit.user.application.service;

import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.UsageUseCase;
import com.likelion.answerfit.user.application.port.out.MemberActivityPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.application.port.out.UserPort.InterviewLimitSetting;

/** docs/backend/user/interview-limit.md */
@Service
@Transactional(readOnly = true)
public class UsageService implements UsageUseCase {

    private final UserPort userPort;
    private final MemberActivityPort activityPort;
    private final InterviewLimits limits;

    public UsageService(UserPort userPort, MemberActivityPort activityPort, InterviewLimits limits) {
        this.userPort = userPort;
        this.activityPort = activityPort;
        this.limits = limits;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireRemainingForUpdate(Long userId) {
        userPort.findActiveByIdForUpdate(userId)
                .orElseThrow(() -> new CustomException(ErrorCode.UNAUTHORIZED));
        var usage = getUsage(userId);
        if (usage.exhausted()) {
            throw new CustomException(ErrorCode.INTERVIEW_LIMIT_REACHED,
                    "볼 수 있는 면접을 모두 봤어요(계정당 %d회). 더 보려면 관리자에게 문의해 주세요.".formatted(usage.interviewLimit()));
        }
    }

    @Override
    public UsageView getUsage(Long userId) {
        InterviewLimitSetting setting = userPort.findActiveInterviewLimit(userId)
                .orElseThrow(() -> new CustomException(ErrorCode.UNAUTHORIZED));
        Integer limit = limits.effective(setting);
        // 가입 뒤 시작한 모든 회차를 센다.
        long used = activityPort.countInterviewsSince(userId, Instant.EPOCH);
        return new UsageView(limit, used, limit == null ? null : Math.max(0, limit - used));
    }
}
