package com.likelion.answerfit.user.application.service;

import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
    public UsageView getUsage(Long userId) {
        InterviewLimitSetting setting = userPort.findActiveInterviewLimit(userId)
                .orElseThrow(() -> new CustomException(ErrorCode.UNAUTHORIZED));
        Integer limit = limits.effective(setting);
        // 가입 뒤 시작한 모든 회차를 센다.
        long used = activityPort.countInterviewsSince(userId, Instant.EPOCH);
        return new UsageView(limit, used, limit == null ? null : Math.max(0, limit - used));
    }
}
