package com.likelion.answerfit.user.application.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.UsageUseCase;
import com.likelion.answerfit.user.application.port.out.MemberActivityPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.application.port.out.UserPort.DailyLimitSetting;
import com.likelion.answerfit.user.domain.model.KoreanDate;

/** docs/backend/user/daily-limit.md */
@Service
@Transactional(readOnly = true)
public class UsageService implements UsageUseCase {

    private final UserPort userPort;
    private final MemberActivityPort activityPort;
    private final DailyLimits limits;
    private final Clock clock;

    @Autowired
    public UsageService(UserPort userPort, MemberActivityPort activityPort, DailyLimits limits) {
        this(userPort, activityPort, limits, Clock.systemUTC());
    }

    UsageService(UserPort userPort, MemberActivityPort activityPort, DailyLimits limits, Clock clock) {
        this.userPort = userPort;
        this.activityPort = activityPort;
        this.limits = limits;
        this.clock = clock;
    }

    @Override
    public UsageView getUsage(Long userId) {
        DailyLimitSetting setting = userPort.findActiveDailyLimit(userId)
                .orElseThrow(() -> new CustomException(ErrorCode.UNAUTHORIZED));
        int limit = limits.effective(setting.custom());
        Instant todayStart = KoreanDate.today(clock).atStartOfDay(KoreanDate.ZONE).toInstant();
        long used = activityPort.countInterviewsSince(userId, todayStart);
        return new UsageView(limit, used, Math.max(0, limit - used));
    }
}
