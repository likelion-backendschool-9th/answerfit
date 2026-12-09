package com.likelion.answerfit.user.adapter.out.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.user.application.port.out.AdminMemberReadPort;
import com.likelion.answerfit.user.domain.model.SocialProvider;
import com.likelion.answerfit.user.domain.model.UserStatus;

import lombok.RequiredArgsConstructor;

/** 관리자 회원 화면용 조회. 목록은 한 번의 쿼리로 읽는다 */
@Component
@RequiredArgsConstructor
public class AdminMemberReadAdapter implements AdminMemberReadPort {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public List<MemberRow> findAllActive() {
        return jdbc.query("""
                select u.id, u.nickname, u.email, u.password_hash, u.created_at, u.last_login_at, u.status,
                       u.suspended_reason, u.suspended_until, u.interview_limit, u.interview_unlimited,
                       (select a.provider from user_social_accounts a where a.user_id = u.id order by a.id limit 1) as provider
                from users u
                where u.deleted_at is null
                order by u.id
                """, Map.of(), (rs, row) -> {
            String provider = rs.getString("provider");
            Timestamp lastLogin = rs.getTimestamp("last_login_at");
            java.sql.Date until = rs.getDate("suspended_until");
            return new MemberRow(rs.getLong("id"), rs.getString("nickname"), rs.getString("email"),
                    rs.getString("password_hash") != null, provider == null ? null : SocialProvider.valueOf(provider),
                    rs.getTimestamp("created_at").toInstant(), lastLogin == null ? null : lastLogin.toInstant(),
                    UserStatus.valueOf(rs.getString("status")), rs.getString("suspended_reason"),
                    until == null ? null : until.toLocalDate(), rs.getObject("interview_limit", Integer.class),
                    rs.getBoolean("interview_unlimited"));
        });
    }

    @Override
    public long countJoinedSince(Instant from) {
        return count("created_at", from);
    }

    @Override
    public long countLoggedInSince(Instant from) {
        return count("last_login_at", from);
    }

    @Override
    public long countReleasedSince(Instant from) {
        return count("suspension_released_at", from);
    }

    @Override
    public List<AdminRow> findAdmins() {
        // 지정한 관리자가 탈퇴했어도 행은 남아 "탈퇴회원"으로 보인다
        return jdbc.query("""
                select u.id, u.nickname, u.email, u.admin_granted_at, g.nickname as granted_by
                from users u
                left join users g on g.id = u.admin_granted_by
                where u.deleted_at is null and u.role = 'ADMIN'
                order by u.admin_granted_at nulls first, u.id
                """, Map.of(), (rs, row) -> {
            Timestamp grantedAt = rs.getTimestamp("admin_granted_at");
            return new AdminRow(rs.getLong("id"), rs.getString("nickname"), rs.getString("email"),
                    grantedAt == null ? null : grantedAt.toInstant(), rs.getString("granted_by"));
        });
    }

    /** column은 이 클래스 안에서 정한 열 이름만 받는다 */
    private long count(String column, Instant from) {
        Long count = jdbc.queryForObject("select count(*) from users where deleted_at is null and " + column + " >= :from",
                Map.of("from", Timestamp.from(from)), Long.class);
        return count == null ? 0 : count;
    }
}
