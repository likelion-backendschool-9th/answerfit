package com.likelion.answerfit.user.application.service;

import java.time.Clock;
import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.audit.application.port.in.AdminAction;
import com.likelion.answerfit.audit.application.port.in.RecordAdminAction;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.AdminAccountUseCase;
import com.likelion.answerfit.user.application.port.out.AdminMemberReadPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.KoreanDate;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.User;

/** docs/backend/user/admin-roles.md */
@Service
@Transactional
public class AdminAccountService implements AdminAccountUseCase {

    private final UserPort userPort;
    private final AdminMemberReadPort readPort;
    private final RecordAdminAction audit;
    private final Clock clock;

    @Autowired
    public AdminAccountService(UserPort userPort, AdminMemberReadPort readPort, RecordAdminAction audit) {
        this(userPort, readPort, audit, Clock.systemUTC());
    }

    AdminAccountService(UserPort userPort, AdminMemberReadPort readPort, RecordAdminAction audit, Clock clock) {
        this.userPort = userPort;
        this.readPort = readPort;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdminAccountView> admins() {
        return readPort.findAdmins().stream()
                .map(row -> new AdminAccountView(row.id(), row.nickname(), row.email(), row.grantedAt(), row.grantedBy()))
                .toList();
    }

    @Override
    public void grant(Long adminId, String email) {
        String trimmed = email == null ? "" : email.strip();
        if (trimmed.isEmpty()) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "관리자로 지정할 회원의 이메일을 써 주세요.");
        }
        Set<Long> admins = lockAdminsAs(adminId);
        User member = userPort.findActiveByEmail(trimmed).orElseThrow(() -> new CustomException(ErrorCode.USER_NOT_FOUND));
        if (admins.contains(member.getId())) {
            throw new CustomException(ErrorCode.ALREADY_ADMIN);
        }
        if (member.isSuspendedOn(KoreanDate.today(clock))) {
            throw new CustomException(ErrorCode.ALREADY_SUSPENDED);
        }
        userPort.changeRole(member.getId(), Role.ADMIN, adminId, clock.instant());
        audit.record(new RecordAdminAction.Entry(adminId, AdminAction.ADMIN_GRANT, member.getId().toString(),
                member.getNickname(), null, null));
    }

    @Override
    public void revoke(Long adminId, Long memberId) {
        if (memberId.equals(adminId)) {
            throw new CustomException(ErrorCode.CANNOT_REVOKE_SELF);
        }
        Set<Long> admins = lockAdminsAs(adminId);
        User member = userPort.findActiveById(memberId).orElseThrow(() -> new CustomException(ErrorCode.USER_NOT_FOUND));
        if (!admins.contains(memberId)) {
            throw new CustomException(ErrorCode.NOT_ADMIN);
        }
        userPort.changeRole(memberId, Role.USER, null, null);
        audit.record(new RecordAdminAction.Entry(adminId, AdminAction.ADMIN_REVOKE, memberId.toString(), member.getNickname(),
                null, null));
    }

    /** 관리자 행을 잠근 뒤에도 요청한 사람이 관리자인지 다시 본다. 잠금을 기다리는 사이 해제됐을 수 있다 */
    private Set<Long> lockAdminsAs(Long adminId) {
        Set<Long> admins = userPort.lockAdminIds();
        if (!admins.contains(adminId)) {
            throw new CustomException(ErrorCode.FORBIDDEN);
        }
        return admins;
    }
}
