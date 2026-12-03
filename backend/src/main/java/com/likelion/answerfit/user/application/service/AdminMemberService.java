package com.likelion.answerfit.user.application.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.AdminMemberUseCase;
import com.likelion.answerfit.user.application.port.in.AdminMemberView;
import com.likelion.answerfit.user.application.port.in.MemberSummaryView;
import com.likelion.answerfit.user.application.port.out.AdminMemberReadPort;
import com.likelion.answerfit.user.application.port.out.AdminMemberReadPort.MemberRow;
import com.likelion.answerfit.user.application.port.out.MemberActivityPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.application.port.out.UserPort.InterviewLimitSetting;
import com.likelion.answerfit.user.domain.model.KoreanDate;
import com.likelion.answerfit.user.domain.model.User;
import com.likelion.answerfit.user.domain.model.UserStatus;

/** docs/backend/user/admin-members.md */
@Service
@Transactional
public class AdminMemberService implements AdminMemberUseCase {

    /** 프론트의 정지 사유 입력 상한과 같다 */
    static final int REASON_MAX = 300;

    private final UserPort userPort;
    private final AdminMemberReadPort readPort;
    private final MemberActivityPort activityPort;
    private final InterviewLimits limits;
    private final Clock clock;

    @Autowired
    public AdminMemberService(UserPort userPort, AdminMemberReadPort readPort, MemberActivityPort activityPort,
            InterviewLimits limits) {
        this(userPort, readPort, activityPort, limits, Clock.systemUTC());
    }

    AdminMemberService(UserPort userPort, AdminMemberReadPort readPort, MemberActivityPort activityPort,
            InterviewLimits limits, Clock clock) {
        this.userPort = userPort;
        this.readPort = readPort;
        this.activityPort = activityPort;
        this.limits = limits;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdminMemberView> members() {
        LocalDate today = KoreanDate.today(clock);
        Map<Long, Long> questions = activityPort.questionCountsByMember();
        Map<Long, Long> interviews = activityPort.interviewCountsByMember();
        return readPort.findAllActive().stream()
                .map(row -> view(row, today, questions.getOrDefault(row.id(), 0L), interviews.getOrDefault(row.id(), 0L),
                        limits.effective(new InterviewLimitSetting(row.interviewLimit(), row.interviewUnlimited()))))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public MemberSummaryView summary() {
        LocalDate today = KoreanDate.today(clock);
        Instant todayStart = today.atStartOfDay(KoreanDate.ZONE).toInstant();
        Instant weekStart = today.minusDays(6).atStartOfDay(KoreanDate.ZONE).toInstant();
        Instant monthStart = today.withDayOfMonth(1).atStartOfDay(KoreanDate.ZONE).toInstant();
        return new MemberSummaryView(readPort.countJoinedSince(weekStart), readPort.countLoggedInSince(todayStart),
                activityPort.countInterviewsSince(monthStart), readPort.countReleasedSince(weekStart));
    }

    @Override
    public void suspend(Long adminId, Long memberId, LocalDate releaseOn, String reason) {
        String trimmed = reason == null ? "" : reason.strip();
        if (trimmed.isEmpty() || trimmed.codePointCount(0, trimmed.length()) > REASON_MAX) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "정지 사유는 1~300자로 써 주세요.");
        }
        if (memberId.equals(adminId)) {
            throw new CustomException(ErrorCode.CANNOT_SUSPEND_SELF);
        }
        LocalDate today = KoreanDate.today(clock);
        if (releaseOn != null && !releaseOn.isAfter(today)) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "정지가 풀리는 날은 내일부터 고를 수 있어요.");
        }
        User member = member(memberId);
        if (member.isSuspendedOn(today)) {
            throw new CustomException(ErrorCode.ALREADY_SUSPENDED);
        }
        member.suspend(trimmed, releaseOn, today);
        userPort.save(member);
    }

    @Override
    public void release(Long memberId) {
        User member = member(memberId);
        if (!member.isSuspendedOn(KoreanDate.today(clock))) {
            throw new CustomException(ErrorCode.NOT_SUSPENDED);
        }
        member.activate();
        userPort.save(member);
    }

    @Override
    public void changeInterviewLimit(Long memberId, Integer limit, boolean unlimited) {
        if (!unlimited && limit != null && (limit < InterviewLimits.MIN || limit > InterviewLimits.MAX)) {
            throw new CustomException(ErrorCode.INVALID_INPUT,
                    "면접 한도는 %d~%d회로 정해 주세요.".formatted(InterviewLimits.MIN, InterviewLimits.MAX));
        }
        member(memberId);
        userPort.changeInterviewLimit(memberId, limit, unlimited);
    }

    private User member(Long memberId) {
        return userPort.findActiveById(memberId).orElseThrow(() -> new CustomException(ErrorCode.USER_NOT_FOUND));
    }

    private static AdminMemberView view(MemberRow row, LocalDate today, long questions, long interviews, Integer limit) {
        LocalDate joinedOn = LocalDate.ofInstant(row.createdAt(), KoreanDate.ZONE);
        LocalDate lastSeenOn = row.lastLoginAt() == null ? joinedOn : LocalDate.ofInstant(row.lastLoginAt(), KoreanDate.ZONE);
        boolean suspended = row.status() == UserStatus.SUSPENDED
                && (row.suspendedUntil() == null || today.isBefore(row.suspendedUntil()));
        return new AdminMemberView(row.id(), row.nickname(), row.email(), row.hasPassword() ? null : row.firstProvider(),
                joinedOn, lastSeenOn, interviews, questions,
                suspended ? new AdminMemberView.Suspension(row.suspendedUntil(), row.suspendedReason()) : null,
                limit, row.interviewUnlimited() || row.interviewLimit() != null);
    }
}
