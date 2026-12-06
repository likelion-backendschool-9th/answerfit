package com.likelion.answerfit.user.adapter.out.persistence.entity;

import java.time.Instant;
import java.time.LocalDate;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.UpdateTimestamp;

import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.User;
import com.likelion.answerfit.user.domain.model.UserStatus;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 이메일·닉네임 유니크는 "탈퇴 회원 제외(+이메일 대소문자 무시)" 부분 인덱스라 @Table로 표현할 수 없어 DDL에서 관리한다.
@Entity
@Table(name = "users")
@SQLRestriction("deleted_at IS NULL")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "email", nullable = false, length = 255)
    private String email;

    @Column(name = "password_hash", length = 255)
    private String passwordHash;

    @Column(name = "nickname", nullable = false, length = 30)
    private String nickname;

    @Column(name = "profile_image_key", length = 500)
    private String profileImageKey;

    /** 가입할 때만 정하고, 뒤로는 UserPort.changeRole로만 바꾼다. 먼저 읽은 회원을 저장해 바뀐 역할을 되돌리지 않기 위해서다 */
    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20, updatable = false)
    private Role role;

    /** 관리자로 지정한 시각과 지정한 관리자. SQL로 지정한 첫 관리자와 임시 관리자는 비어 있다. UserPort.changeRole로만 바꾼다 */
    @Column(name = "admin_granted_at", insertable = false, updatable = false)
    private Instant adminGrantedAt;

    @Column(name = "admin_granted_by", insertable = false, updatable = false)
    private Long adminGrantedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private UserStatus status;

    @Column(name = "suspended_at")
    private Instant suspendedAt;

    @Column(name = "suspended_reason", length = 500)
    private String suspendedReason;

    @Column(name = "suspended_until")
    private LocalDate suspendedUntil;

    @Column(name = "suspension_released_at")
    private Instant suspensionReleasedAt;

    /** 회원별 계정당 면접 한도. null이면 설정의 기본값. UserPort.changeInterviewLimit으로만 바꾼다 */
    @Column(name = "interview_limit", updatable = false)
    private Integer interviewLimit;

    /** true면 면접 횟수를 제한하지 않는다. UserPort.changeInterviewLimit으로만 바꾼다 */
    @Column(name = "interview_unlimited", nullable = false, updatable = false)
    private boolean interviewUnlimited;

    /** 마지막으로 로그인한 시각. 도메인 모델은 모르고, 로그인할 때 UserPort.recordLogin으로만 바꾼다 */
    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public static UserJpaEntity from(User user) {
        UserJpaEntity entity = new UserJpaEntity();
        entity.role = user.getRole();
        entity.apply(user);
        return entity;
    }

    /** 도메인 회원의 값으로 바꾼다. ID와 역할은 바꾸지 않는다(역할은 UserPort.changeRole). 이메일은 탈퇴할 때만 바뀐다 */
    public void apply(User user) {
        this.email = user.getEmail();
        this.passwordHash = user.getPasswordHash();
        this.nickname = user.getNickname();
        this.profileImageKey = user.getProfileImageKey();
        this.status = user.getStatus();
        this.suspendedAt = user.getSuspendedAt();
        this.suspendedReason = user.getSuspendedReason();
        this.suspendedUntil = user.getSuspendedUntil();
        this.suspensionReleasedAt = user.getSuspensionReleasedAt();
        this.deletedAt = user.getDeletedAt();
    }

    public User toDomain() {
        return User.restore(id, email, passwordHash, nickname, profileImageKey, role, status, suspendedAt, suspendedReason,
                suspendedUntil, suspensionReleasedAt, deletedAt);
    }
}
